# DigitalDiary architecture and developer guide

This guide describes how the app is built so that it can be changed safely. Everything here is taken from the code on the `release/v2.0` branch. For build instructions see the [README](../README.md).

All Java sources live in one package, `androidsamples.java.DigitalDiary`, under [app/src/main/java/androidsamples/java/DigitalDiary/](../app/src/main/java/androidsamples/java/DigitalDiary/). Paths below are relative to that folder unless they start with `../`.

## Contents

- [Layers](#layers)
- [Data model](#data-model)
- [Database version and schema changes](#database-version-and-schema-changes)
- [Screens and navigation](#screens-and-navigation)
- [Lock screen](#lock-screen)
- [Export / import](#export--import)
- [Threading](#threading)
- [Resources and theming](#resources-and-theming)
- [Tests](#tests)
- [How to make common changes](#how-to-make-common-changes)
- [Known bugs and quirks](#known-bugs-and-quirks)

## Layers

```mermaid
flowchart TD
    UI["Activities and Fragments<br/>MonthFragment, MonthPicker, DayFragment,<br/>DayViewFragment, DayEditFragment, DatePickerFragment"]
    VM["AppViewModel"]
    Repo["DiaryRepository (singleton)<br/>single-thread Executor for writes"]
    DB["DiaryRoomDatabase (Room, version 1)<br/>file: digital_diary_table"]
    DAO["DiaryEntryDAO"]
    Entity["DiaryEntry (table diary_table)<br/>+ DiaryTypeConverters"]
    App["DiaryApplication.onCreate()"]

    App -- "DiaryRepository.init(context)" --> Repo
    UI -- "calls / observes LiveData" --> VM
    VM --> Repo
    Repo -- "builds" --> DB
    DB -- "journalEntryDao()" --> DAO
    DAO --> Entity
```

| Layer | File | Notes |
|---|---|---|
| Application | [DiaryApplication.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryApplication.java) | Registered in the manifest as `android:name=".DiaryApplication"`. Its only job is `DiaryRepository.init(this)`. |
| Entity | [DiaryEntry.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryEntry.java) | One Room entity for both month folders and diary entries. |
| DAO | [DiaryEntryDAO.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryEntryDAO.java) | Insert/update/delete plus `LiveData` queries. |
| Database | [DiaryRoomDatabase.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryRoomDatabase.java) | `@Database(entities = {DiaryEntry.class}, version = 1, exportSchema = false)`, uses `DiaryTypeConverters`. |
| Repository | [DiaryRepository.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryRepository.java) | Process-wide singleton. Builds the database (file name `digital_diary_table`) and wraps every DAO call. `getInstance()` throws if `init()` was not called. |
| ViewModel | [AppViewModel.java](../app/src/main/java/androidsamples/java/DigitalDiary/AppViewModel.java) | Thin pass-through to the repository, plus `loadEntry(UUID)` / `getEntryLiveData()` (a `switchMap` over the selected ID). There is no ViewModel factory; the no-arg constructor calls `DiaryRepository.getInstance()`. |
| UI | Activities and fragments | See [Screens and navigation](#screens-and-navigation). |

ViewModel scoping is not uniform:
- `MonthFragment` and `DayFragment` use `new ViewModelProvider(this)` (fragment-scoped).
- `DayViewFragment` and `DayEditFragment` use `new ViewModelProvider(requireActivity())`, so they share one activity-scoped instance and its selected entry ID.
- `MonthPicker` calls `new AppViewModel()` directly, bypassing `ViewModelProvider`.

## Data model

### `DiaryEntry` (table `diary_table`)

| Java field | Column | Type in DB | Default (constructor) | Meaning |
|---|---|---|---|---|
| `mUid` (public, `@PrimaryKey`, `@NonNull`) | `id` | TEXT (UUID) | `UUID.randomUUID()` | Row ID |
| `mGroup` | `group` | TEXT (UUID) | `843e44ed-6e97-4930-858f-12ead8dea0bf` | Parent folder ID, or the root sentinel for folders |
| `mText` | `text` | TEXT | `""` | Entry body |
| `mDesc` | `desc` | TEXT | `""` | Short description |
| `mDay` | `day` | INTEGER | `1` | Day of month, 1-31 |
| `mMonth` | `month` | INTEGER | `0` | Month, **0-based** (`0` = January, as in `java.util.Calendar`) |
| `mYear` | `year` | INTEGER | `2021` | Year |

`group` is an SQL keyword, so DAO queries quote it with backticks.

### Folders and entries share one table

There is no separate folder table. The hierarchy is encoded in the `group` column:

- A **month folder** is a `DiaryEntry` whose `group` is the root sentinel UUID `843e44ed-6e97-4930-858f-12ead8dea0bf`. Only its `month` and `year` matter; `text` and `desc` stay empty. The sentinel is defined twice: as the default in the `DiaryEntry` constructor and as `MainActivity.grp`.
- A **diary entry** is a `DiaryEntry` whose `group` is the `id` of its folder.

Queries that depend on this:

| DAO method | SQL | Used for |
|---|---|---|
| `getAllGroups(grp)` | `SELECT * FROM diary_table WHERE group = :grp` | Folder list. `DiaryRepository.getAllGroups()` passes `MainActivity.grp`. |
| `getAllEntriesOfGroup(group)` | Same SQL as above | Entries in a folder. |
| `getEntry(id)` | `WHERE id = :id` | One row (entry or folder). |
| `deleteGroup(group)` | `DELETE ... WHERE group = :group OR id = :group` | Deletes a folder row and all its entries in one statement. |
| `getAllEntries()` / `deleteAll()` | Whole table | Export and "Delete Data". |

Sorting is done in memory, not in SQL: both list adapters call `Collections.sort(list, new entryCompare())`, which orders by year, then month, then day ([entryCompare.java](../app/src/main/java/androidsamples/java/DigitalDiary/entryCompare.java)).

### Type converters

[DiaryTypeConverters.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryTypeConverters.java) maps `UUID` to and from its `toString()` form, so `id` and `group` are stored as TEXT. Existing databases and export files depend on this representation, so keep the converter if you touch UUID handling.

## Database version and schema changes

- The database is at **version 1** and has never been migrated.
- `exportSchema = false`, so there is no schema JSON history in the repo.
- `DiaryRepository` builds the database with `Room.databaseBuilder(...).build()`: no `addMigrations(...)` and no `fallbackToDestructiveMigration()`.

Consequences:
- If you change the entity (add, rename or remove a column) **without** bumping `version`, Room throws at start-up because the schema hash no longer matches.
- If you bump `version` **without** a `Migration`, Room throws because no migration path exists. Do not add `fallbackToDestructiveMigration()` unless losing every diary entry on upgrade is acceptable.

Procedure for a schema change:
1. Edit `DiaryEntry`.
2. Increase `version` in `@Database` in `DiaryRoomDatabase`.
3. Write a `Migration` for the step, for example:
   ```java
   static final Migration MIGRATION_1_2 = new Migration(1, 2) {
       @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
           db.execSQL("ALTER TABLE diary_table ADD COLUMN mood INTEGER NOT NULL DEFAULT 0");
       }
   };
   ```
   and register it in `DiaryRepository` with `.addMigrations(MIGRATION_1_2)` before `.build()`.
4. Recommended: set `exportSchema = true` and add `annotationProcessorOptions { arguments += ["room.schemaLocation": "$projectDir/schemas".toString()] }` under `defaultConfig.javaCompileOptions` in [app/build.gradle](../app/build.gradle), and commit the generated JSON, so later migrations can be checked and tested.
5. Update [export/import](#export--import) if the new field should be backed up.
6. Test the upgrade on a device that already has v1 data, not only on a fresh install.

## Screens and navigation

### Activities

[AndroidManifest.xml](../app/src/main/AndroidManifest.xml) declares two activities:

| Activity | Role |
|---|---|
| [LockScreenActivity](../app/src/main/java/androidsamples/java/DigitalDiary/LockScreenActivity.java) | Launcher (`MAIN`/`LAUNCHER`), theme `Theme.DigitalDiary.NoActionBar`. See [Lock screen](#lock-screen). |
| [MainActivity](../app/src/main/java/androidsamples/java/DigitalDiary/MainActivity.java) | Hosts a `NavHostFragment` (`R.id.nav_host_fragment` in [activity_main.xml](../app/src/main/res/layout/activity_main.xml)) with [nav_graph.xml](../app/src/main/res/navigation/nav_graph.xml). Exported, with a bare `VIEW` intent filter. |

`MainActivity` also:
- stores the `NavController` in a **static** field, `MainActivity.navController`, which most fragments use to navigate;
- implements `MonthFragment.GroupCallbacks` (`onMonthAdded`, `onMonthSelected`) and `DayFragment.Callbacks` (`onEntrySelected`). Those fragments cast their host activity to these interfaces in `onAttach`, so they can only be hosted by `MainActivity`;
- provides static helpers `getMonthYear(month, year)` (e.g. "March, 2022", from a month-name map filled in `onCreate`) and `getSuperscript(day)` ("st", "nd", "rd", "th");
- calls `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_NO)` in `onCreate`.

The action bar is not connected to the `NavController` (no `setupActionBarWithNavController`), so there is no Up arrow; back navigation is the system Back button. Fragments return to the previous screen with `requireActivity().onBackPressed()`.

### Navigation graph

```mermaid
flowchart LR
    Lock["LockScreenActivity"] -- "correct passcode<br/>(Intent, NEW_TASK | CLEAR_TASK)" --> Month
    subgraph MainActivity ["MainActivity / nav_graph.xml"]
        Month["monthFragment<br/>MonthFragment (start)"]
        Picker["monthPicker<br/>MonthPicker<br/>args: id, edit"]
        Day["DayFragment<br/>args: group"]
        View["dayViewFragment<br/>DayViewFragment<br/>args: id"]
        Edit["DayEditFragment<br/>args: entryId, edit, group"]
        Date["DatePickerFragment (dialog)<br/>args: edit"]
        Month -- "monthAddedAction" --> Picker
        Month -- "groupSelectedAction" --> Day
        Day -- "addEntryAction" --> Edit
        Day -- "action_DayFragment_to_dayViewFragment" --> View
        View -- "action_dayViewFragment_to_DayEditFragment" --> Edit
        Edit -- "datePickerAction" --> Date
    end
```

| Destination ID | Class | Safe-args arguments (all required) | Outgoing actions |
|---|---|---|---|
| `monthFragment` (start) | `MonthFragment` | none | `groupSelectedAction` → `DayFragment`; `monthAddedAction` → `monthPicker` |
| `monthPicker` | `MonthPicker` | `id: UUID`, `edit: boolean` | none |
| `DayFragment` | `DayFragment` | `group: UUID` (folder ID) | `addEntryAction` → `DayEditFragment`; `action_DayFragment_to_dayViewFragment` → `dayViewFragment` |
| `dayViewFragment` | `DayViewFragment` | `id: UUID` (entry ID) | `action_dayViewFragment_to_DayEditFragment` → `DayEditFragment` |
| `DayEditFragment` | `DayEditFragment` | `entryId: UUID`, `edit: boolean`, `group: UUID` | `datePickerAction` → `DatePickerFragment` |
| `DatePickerFragment` (`<dialog>`) | `DatePickerFragment` | `edit: boolean` (not read by the class) | none |

Transitions: the slide actions use `slide_in_right` / `slide_out_left` (pop: `slide_in_left` / `slide_out_right`); `DayFragment` → `dayViewFragment` uses `fade_in` / `fade_out`.

The safe-args Gradle plugin (`androidx.navigation.safeargs`) generates `*Directions` and `*Args` classes from the graph at build time (for example `MonthFragmentDirections.monthAddedAction(id, edit)` and `DayFragmentArgs.fromBundle(getArguments()).getGroup()`). They are not in the source tree; rebuild after editing the graph.

### What each screen does

- **[MonthFragment](../app/src/main/java/androidsamples/java/DigitalDiary/MonthFragment.java)**: lists folders (`getAllGroups()`) in a `RecyclerView` (item layout `fragment_entry_month.xml`). FAB → `onMonthAdded(randomUUID, false)`. Item tap → `onMonthSelected(folderId)`. Pencil icon → `monthAddedAction(folderId, true)`. Delete icon → confirm, then `deleteGroup(folderId)`. Overflow menu ([fragment_months_list.xml](../app/src/main/res/menu/fragment_months_list.xml)): Export Data, Import Data, Delete Data.
- **[MonthPicker](../app/src/main/java/androidsamples/java/DigitalDiary/MonthPicker.java)**: a year field (pre-filled with the current year) and twelve month buttons. Tapping a month either inserts a new folder row (`edit == false`; the `id` argument is ignored and a new `DiaryEntry` gets its own random ID) or updates the loaded folder's month and year (`edit == true`), then goes back.
- **[DayFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DayFragment.java)**: loads the folder row to show its title (`txt_grp`) and lists `getAllEntriesOfGroup(group)` (item layout `fragment_entry.xml`). FAB → `addEntryAction(randomUUID, false, group)`. Item tap → `onEntrySelected(entryId)`. Per-item delete icon and a toolbar "delete folder" action.
- **[DayViewFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DayViewFragment.java)**: read-only view of one entry. Toolbar edit action → `DayEditFragment` with `edit = true` and the entry's group.
- **[DayEditFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DayEditFragment.java)**: description and text fields, date button, Save button, toolbar delete action. For a new entry (`edit == false`) it creates a `DiaryEntry` in `onCreate`, sets its group, and defaults the date to today. For an existing entry it loads it through `AppViewModel.loadEntry`. Save calls `insert` or `update` and goes back.
- **[DatePickerFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DatePickerFragment.java)**: a `DatePickerDialog` that opens on today's date. The chosen date is written to the **public static** fields `DayEditFragment.day/month/year`, and the button text is updated by finding `R.id.btn_entry_date` in the activity's view hierarchy.

## Lock screen

Implementation: [LockScreenActivity.java](../app/src/main/java/androidsamples/java/DigitalDiary/LockScreenActivity.java) and [activity_lock_screen.xml](../app/src/main/res/layout/activity_lock_screen.xml).

- The layout is a black `ConstraintLayout` with seven transparent buttons. `lock_btn1`-`lock_btn6` are 30% x 30% zones: 1 top-left, 2 top-right, 3 middle-left, 4 middle-right, 5 bottom-left, 6 bottom-right. `lock_check` is a full-height strip, 20% of the width, in the centre.
- Each zone appends its digit to an in-memory string. Tapping `lock_check` compares the string with the constant `PASSWORD` (a five-digit string in the source).
- Match: toast "Welcome Back", start `MainActivity` with `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK` (removing the lock screen from the back stack), fade transition.
- Mismatch: clear the string, increment a counter, toast "Incorrect Password". On the third failure, `finish()` and `System.exit(0)`.

Where the password is stored: only as a string literal in the class. There is no settings screen, no hashing and no persistent storage; changing it means editing the constant and rebuilding.

Security weaknesses, stated plainly:
1. The passcode is in plain text in the source and in the APK, where decompiling recovers it trivially.
2. `MainActivity` is `android:exported="true"` with a `VIEW` intent filter, so it can be started directly (for example `adb shell am start -n androidsamples.java.DigitalDiary/.MainActivity`, or by another app), bypassing the lock.
3. The lock only runs when `LockScreenActivity` is launched. Nothing in `MainActivity` re-locks when the app returns from the background.
4. The failed-attempt counter is an instance field, reset on every launch, so the three-attempt limit does not slow down guessing. Only digits 1-6 exist.
5. The Room database is plain SQLite in app-private storage, and `android:allowBackup="true"` with an empty [backup_descriptor.xml](../app/src/main/res/xml/backup_descriptor.xml) means it is included in device backups. Exported files are written to shared storage in plain text.

If the lock is meant to protect anything, the minimum fixes are: make `MainActivity` non-exported and remove its intent filter; store a salted hash of a user-chosen PIN (or use `BiometricPrompt` / device credentials); re-check on `onStart` after a timeout; exclude the database from backups or encrypt it.

## Export / import

Implemented in `MonthFragment` (`exportCSV()`, `importCSV()`, `checkStoragePermission()`, `requestStoragePermission()`).

### File location

`Environment.getExternalStorageDirectory() + "/DigitalDiary/diary.csv"`, i.e. `/sdcard/DigitalDiary/diary.csv` on most devices. Export creates the folder if needed and overwrites the file.

### Format

Despite the `.csv` name, the file is not row-based CSV. Every row of `diary_table` (folders and entries) is written as seven fields, **each followed by the literal delimiter `==>>`**, with no record separator:

```
day==>>month==>>year==>>id==>>group==>>desc==>>text==>>day==>>month==>>...
```

- Field order is fixed: `day`, `month` (0-based), `year`, `id`, `group`, `desc`, `text`.
- Newlines inside `text` or `desc` are written as-is.
- Nothing is escaped.

Export (`exportCSV`) observes `getAllEntries()` once, writes the file with a `FileWriter` in the observer, and then removes the observer.

Import (`importCSV`):
1. Reads the file with opencsv's `CSVReader`, joins each parsed line's fields back together with `,` and lines with `\n`.
2. Splits the whole string on `==>>`.
3. Consumes the tokens seven at a time, building a `DiaryEntry` with the **original** `id` and `group`, and calls `insert` for each.

The opencsv dependency is used only for this read step. Because `CSVReader` treats double quotes as quoting characters, text containing `"` may be altered on import. Text containing `==>>` shifts every following field.

Import does not clear existing data. Because IDs are preserved and `@Insert` uses Room's default `ABORT` conflict strategy, importing rows whose IDs already exist throws `SQLiteConstraintException` on the repository's executor thread, which terminates the app. Parsing errors (for example a non-numeric day) are caught and shown as a toast, but rows parsed before the error have already been queued for insertion.

If you change the format, keep the import able to read the existing 7-field layout so old backups still load.

### Storage permission flow

Manifest permissions: `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="29"`), `MANAGE_EXTERNAL_STORAGE`.

```
Export/Import menu item -> confirmation dialog -> Yes
  checkStoragePermission()
    API 30+ (Android 11+):  Environment.isExternalStorageManager()
    API 21-29:              READ_ and WRITE_EXTERNAL_STORAGE both granted
  granted     -> exportCSV() / importCSV()
  not granted -> requestStoragePermission()
    API 30+:  launch Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION for this package
              (falls back to the generic All-files-access screen if that throws)
              via an ActivityResultLauncher; the result callback only shows a toast
    API 21-29: ActivityCompat.requestPermissions(...) (no result handler)
```

In both cases the export or import does not continue after the permission is granted; the user taps the menu item again.

Caveats:
- Google Play allows `MANAGE_EXTERNAL_STORAGE` only for a narrow set of app types, so a Play release would need a different approach: the Storage Access Framework (`ActivityResultContracts.CreateDocument` / `OpenDocument`), which needs no storage permission.
- The manifest does not set `android:requestLegacyExternalStorage`, so on Android 10 (API 29) scoped storage applies and direct `File` access to the shared-storage root is likely to fail ("Unable to create storage folder").

## Threading

- **Writes** (`insert`, `update`, `delete`, `deleteGroup`, `deleteAll`) go through `DiaryRepository`, which submits them to a private `Executors.newSingleThreadExecutor()`. They run in submission order, off the main thread, and the call returns immediately with no completion callback.
- **Reads** return `LiveData` from Room. Room runs the query on its own background executor and delivers results on the main thread; it re-delivers whenever `diary_table` changes, which is how lists refresh after a write.
- **Exceptions** thrown inside the write executor are not caught and terminate the app (see the import note above).
- **On the main thread:** export file writing, import file reading and parsing, and in-memory sorting.
- **Observer lifecycles:** fragments observe with `requireActivity()` as the `LifecycleOwner`, not `getViewLifecycleOwner()`. Observers therefore outlive the fragment's view and accumulate each time a screen is re-created while `MainActivity` lives. New code should use `getViewLifecycleOwner()`.

## Resources and theming

Under [app/src/main/res/](../app/src/main/res/):

| Folder | Contents |
|---|---|
| `layout/` | `activity_lock_screen`, `activity_main`, `fragment_month` (folder list), `fragment_entry_month` (folder row), `fragment_month_picker`, `fragment_day` (entry list), `fragment_entry` (entry row), `fragment_day_view`, `fragment_day_edit` |
| `menu/` | `fragment_months_list` (Export/Import/Delete Data), `fragment_entry_list` (delete folder), `fragment_day_view` (edit), `fragment_entry_detail` (delete entry) |
| `navigation/` | `nav_graph.xml` |
| `anim/` | `slide_in_left/right`, `slide_out_left/right`, `fade_in/out` (navigation and lock screen transitions); `layout_slide_in` + `item_slide_in` (a `layoutAnimation` on both `RecyclerView`s that slides items in from the right) |
| `values/` | `colors.xml`, `themes.xml`, `strings.xml`, `dimens.xml`, `ic_launcher_background.xml` |
| `values-night/` | `themes.xml`, `strings.xml` |
| `xml/` | `backup_descriptor.xml` (empty) |
| `mipmap-*`, `drawable-v24/` | Launcher icons |

Theme: `Theme.DigitalDiary`, parent `Theme.MaterialComponents.DayNight.DarkActionBar`, with `MyActionBar` for the action bar background and `Theme.DigitalDiary.NoActionBar` for the lock screen.

Colours: the palette is navy `#25283D`, cream `#EFD9CE` and red `#9E2A2B` ([colors.xml](../app/src/main/res/values/colors.xml)). Layouts reference per-screen colour names (`fragment_day_background`, `fragment_entry_text`, `fragment_floating_action`, ...), so re-theming is mostly a matter of editing `colors.xml`. A commented-out green palette at the bottom of that file shows an earlier alternative.

Day/night: `values-night/themes.xml` defines a variant of `Theme.DigitalDiary`, but `MainActivity.onCreate` forces `MODE_NIGHT_NO`, so it only affects the lock screen before `MainActivity` first starts. There is no `values-night/colors.xml`.

Strings: most UI text is hard-coded in Java (toasts, dialog titles and messages). `strings.xml` holds layout labels plus leftovers from another project (`app_name` is "SpendWise"; `rs`, `amount`, `total`, `start_time` and `end_time` are unused). The app label shown on the device is the literal `"DigitalDiary"` in the manifest. `values-night/strings.xml` duplicates the default strings and should probably be deleted.

## Tests

| Test | Location | Status |
|---|---|---|
| `ExampleUnitTest` | [app/src/test/...](../app/src/test/java/androidsamples/java/DigitalDiary/ExampleUnitTest.java) | Template placeholder (`2 + 2 == 4`). Passes with `./gradlew testDebugUnitTest`. |
| `DayEditFragmentTest` | [app/src/androidTest/...](../app/src/androidTest/java/androidsamples/java/DigitalDiary/DayEditFragmentTest.java) | Despite the name, launches `DayFragment` in a `FragmentScenario`, clicks the FAB and expects the `TestNavHostController` to be at `DayEditFragment`. Compiles (`assembleDebugAndroidTest`) but **fails at runtime**: `DayFragment` requires the `group` argument (none is passed), `onAttach` casts the host activity to `DayFragment.Callbacks` (the scenario's empty activity does not implement it), and navigation goes through the static `MainActivity.navController` rather than the test controller. |

Test dependencies (in [app/build.gradle](../app/build.gradle)): JUnit 4.13.2, AndroidX Test ext-junit, Espresso, `fragment-testing` (as `debugImplementation`), `navigation-testing`, `arch core-testing`.

Good first tests to add: `entryCompare` and `MainActivity.getSuperscript` as JVM unit tests; a Room in-memory database test for `DiaryEntryDAO` (`deleteGroup` especially); a round-trip test of the export/import format once that code is moved out of the fragment.

## How to make common changes

### Add a field to entries
1. Add a private field with `@ColumnInfo(name = "...")` and a getter and setter to `DiaryEntry`. Give it a sensible default in the constructor.
2. Follow [Database version and schema changes](#database-version-and-schema-changes): bump the version, add a `Migration`, register it in `DiaryRepository`.
3. UI: add a view to `fragment_day_edit.xml` and read/write it in `DayEditFragment.updateUI()` and `saveEntry()`. Show it in `fragment_day_view.xml` / `DayViewFragment.updateUI()` and, if wanted, in the list row (`fragment_entry.xml`, `DayFragment.EntryViewHolder.bind`).
4. Export/import: to back the field up, append it to `exportCSV()` and teach `importCSV()` to read it. The current importer hard-codes a stride of seven tokens, so changing the record length without versioning the file breaks old backups.

### Add a screen
1. Create the `Fragment` subclass and its layout.
2. Add a `<fragment>` destination to `nav_graph.xml`, with `<argument>` elements for its inputs, and an `<action>` from the source destination (copy the `enterAnim`/`exitAnim` attributes from an existing action for consistent transitions).
3. Build once so safe-args generates `YourFragmentArgs` and `SourceFragmentDirections`.
4. Navigate with `NavHostFragment.findNavController(this).navigate(SourceFragmentDirections.yourAction(...))`. This is preferable to the static `MainActivity.navController`, because it works in `FragmentScenario` tests.
5. For data, get `AppViewModel` from `new ViewModelProvider(...)` (not `new AppViewModel()`), and observe with `getViewLifecycleOwner()`.

### Change the theme
- Colours: edit [values/colors.xml](../app/src/main/res/values/colors.xml); most layouts use these names directly.
- App-wide styles: [values/themes.xml](../app/src/main/res/values/themes.xml) (`Theme.DigitalDiary`, `MyActionBar`).
- To support dark mode: remove or change `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_NO)` in `MainActivity.onCreate`, then provide night colours (a `values-night/colors.xml`) and review `values-night/themes.xml`, which currently differs from the day theme.
- The lock screen sets its status bar to black in code (`LockScreenActivity.onCreate`).
- Raising `targetSdk` to 35 or later turns on edge-to-edge drawing; layouts will then need window-inset handling.

### Bump dependencies or the toolchain
- Library versions are in [app/build.gradle](../app/build.gradle). Plugin versions (AGP, safe-args) are in the root [build.gradle](../build.gradle). Repositories are in [settings.gradle](../settings.gradle).
- Keep `nav_version` in `app/build.gradle` equal to the `androidx.navigation.safeargs` plugin version in the root `build.gradle`.
- The current AndroidX versions are the newest that support `minSdk 21`. Newer appcompat, Room, fragment and navigation releases need `minSdk` 23 or higher; raise `minSdk` first.
- AGP upgrades usually need a matching Gradle wrapper (`./gradlew wrapper --gradle-version <x>`) and may need a newer JDK and Android Studio.
- opencsv 5.x would remove the commons-text and commons-beanutils advisories; check that `CSVReader` behaviour and the `commons-logging` exclusion still apply. Alternatively, drop opencsv: the importer re-joins the parsed fields anyway, so a plain `BufferedReader` would do.
- Verify with `./gradlew clean assembleDebug testDebugUnitTest assembleDebugAndroidTest lintDebug`.

### Change the passcode
Edit the `PASSWORD` constant in `LockScreenActivity`. Only digits 1-6 can be entered. See [Lock screen](#lock-screen) for why this is not real protection.

## Known bugs and quirks

Found while reading the code; none of these are fixed in v2.0.

- **Import crashes on duplicate IDs.** `MonthFragment.importCSV()` inserts rows with their original UUIDs. See [Export / import](#export--import).
- **Wrong dialog text.** The export and import confirmations mention `expenses.csv` in a `ManageExpenses` folder, and the import dialog is titled "Export data" (`MonthFragment.onOptionsItemSelected`).
- **Possible null dereferences when the data has not loaded yet.** `MonthPicker.btnClick()` in edit mode uses `mEntry`, which is set asynchronously; `DayEditFragment.saveEntry()` in edit mode likewise; `DayFragment`'s delete-folder action and `DayViewFragment`'s edit action read `mEntry` fields. A tap before the `LiveData` delivers throws a `NullPointerException`.
- **Editing a folder** pre-fills the year field with the current year, not the folder's year (`MonthPicker.onCreateView`). It updates only the folder row, so its entries keep their old month and year.
- **Entry dates are not tied to their folder.** New entries default to today; the date picker always opens on today, even when editing, and accepts any date.
- **Save toast** says "Item added" for updates as well (`DayEditFragment.saveEntry`).
- **Duplicate DAO queries.** `getAllGroups` and `getAllEntriesOfGroup` run identical SQL.
- **Duplicated constant.** The root sentinel UUID is hard-coded in both `DiaryEntry` and `MainActivity.grp`, and `DiaryRepository.getAllGroups()` reaches into `MainActivity` for it.
- **Unused code.** `entryCompare.month` (a `HashMap`) is never used; the `edit` argument of `DatePickerFragment` is never read; `MonthFragment.STORAGE_REQUEST_CODE` is passed but no result handler exists.
- **`@RequiresApi(Q)` on `MainActivity.onCreate`** does not match `minSdk 21`. It is only an annotation and has no runtime effect, but it misleads lint.
- **Static UI state.** `MainActivity.navController` and `DayEditFragment.day/month/year` are static fields; `DatePickerFragment` updates another fragment's button by looking it up in the activity's view hierarchy.
- **Observer leaks.** See [Threading](#threading).
- **Exported `MainActivity`.** See [Lock screen](#lock-screen).
