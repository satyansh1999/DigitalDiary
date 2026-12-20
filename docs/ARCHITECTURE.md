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
    Repo["DiaryRepository (singleton)<br/>single-thread Executor for writes and backup I/O"]
    DB["DiaryRoomDatabase (Room, version 1)<br/>file: digital_diary_table"]
    DAO["DiaryEntryDAO"]
    Entity["DiaryEntry (table diary_table)<br/>+ DiaryTypeConverters"]
    App["DiaryApplication.onCreate()"]
    Lock["AppLock<br/>(ProcessLifecycleOwner observer)"]
    Backup["DiaryBackup<br/>(file format, no Android deps)"]

    App -- "DiaryRepository.init(context)" --> Repo
    App -- "AppLock.init()" --> Lock
    UI -- "isLocked / markUnlocked / skipNextLock" --> Lock
    UI -- "MonthFragment: write / read diary.csv<br/>(runs on the repository executor)" --> Backup
    UI -- "calls / observes LiveData" --> VM
    VM --> Repo
    Repo -- "builds" --> DB
    DB -- "journalEntryDao()" --> DAO
    DAO --> Entity
```

| Layer | File | Notes |
|---|---|---|
| Application | [DiaryApplication.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryApplication.java) | Registered in the manifest as `android:name=".DiaryApplication"`. Calls `DiaryRepository.init(this)` and `AppLock.init()`. |
| App lock state | [AppLock.java](../app/src/main/java/androidsamples/java/DigitalDiary/AppLock.java) | Static locked/unlocked flag driven by `ProcessLifecycleOwner`. See [Lock screen](#lock-screen). |
| Backup format | [DiaryBackup.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryBackup.java) | Writes and reads `diary.csv`. Plain Java, unit-tested. See [Export / import](#export--import). |
| Entity | [DiaryEntry.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryEntry.java) | One Room entity for both month folders and diary entries. |
| DAO | [DiaryEntryDAO.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryEntryDAO.java) | Insert/update/delete plus `LiveData` queries, and `getAllEntriesNow()` / `insertAllIgnoringConflicts()` for backup (see [Folders and entries share one table](#folders-and-entries-share-one-table)). |
| Database | [DiaryRoomDatabase.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryRoomDatabase.java) | `@Database(entities = {DiaryEntry.class}, version = 1, exportSchema = false)`, uses `DiaryTypeConverters`. |
| Repository | [DiaryRepository.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryRepository.java) | Process-wide singleton. Builds the database (file name `digital_diary_table`) and wraps every DAO call. `getInstance()` throws if `init()` was not called. Also runs backup export/import (`exportEntries`, `importEntries`) and reports the outcome through a `ResultCallback` on the main thread. |
| ViewModel | [AppViewModel.java](../app/src/main/java/androidsamples/java/DigitalDiary/AppViewModel.java) | Thin pass-through to the repository (including `exportEntries` / `importEntries`), plus `loadEntry(UUID)` / `getEntryLiveData()` (a `switchMap` over the selected ID). There is no ViewModel factory; the no-arg constructor calls `DiaryRepository.getInstance()`. |
| UI | Activities and fragments | See [Screens and navigation](#screens-and-navigation). |

ViewModel scoping:
- `MonthFragment`, `MonthPicker` and `DayFragment` use `new ViewModelProvider(this)` (fragment-scoped), so each has its own selected entry ID.
- `DayViewFragment` and `DayEditFragment` use `new ViewModelProvider(requireActivity())`, so they share one activity-scoped instance and its selected entry ID.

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
| `getAllEntries()` | `SELECT * FROM diary_table`, as `LiveData` | Exposed through the repository and ViewModel; no screen uses it at present. |
| `getAllEntriesNow()` | Same SQL, returns a plain `List` (blocking; Room throws if called on the main thread) | Backup export, on the repository executor. |
| `insertAllIgnoringConflicts(list)` | `@Insert(onConflict = IGNORE)`, one transaction | Backup import. Rows whose `id` already exists are skipped, not replaced; the returned row ID is `-1` for each skipped row. |
| `deleteAll()` | Whole table | "Delete Data". |

The plain `insert` keeps Room's default `ABORT` strategy; it is only used for new rows with random IDs.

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
| [LockScreenActivity](../app/src/main/java/androidsamples/java/DigitalDiary/LockScreenActivity.java) | Launcher (`MAIN`/`LAUNCHER`, the only exported activity), theme `Theme.DigitalDiary.NoActionBar`. Also started by `MainActivity` to re-lock. See [Lock screen](#lock-screen). |
| [MainActivity](../app/src/main/java/androidsamples/java/DigitalDiary/MainActivity.java) | Hosts a `NavHostFragment` (`R.id.nav_host_fragment` in [activity_main.xml](../app/src/main/res/layout/activity_main.xml)) with [nav_graph.xml](../app/src/main/res/navigation/nav_graph.xml). `android:exported="false"`, no intent filter: only the app itself can start it. |

`MainActivity` also:
- stores the `NavController` in a **static** field, `MainActivity.navController`, which most fragments use to navigate;
- implements `MonthFragment.GroupCallbacks` (`onMonthAdded`, `onMonthSelected`) and `DayFragment.Callbacks` (`onEntrySelected`). Those fragments cast their host activity to these interfaces in `onAttach`, so they can only be hosted by `MainActivity`;
- provides static helpers `getMonthYear(month, year)` (e.g. "March, 2022", from a month-name map filled in `onCreate`) and `getSuperscript(day)` ("st", "nd", "rd", "th");
- calls `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_NO)` in `onCreate`;
- in `onStart`, if `AppLock.isLocked()`, starts `LockScreenActivity.newRelockIntent(this)` on top of itself with no transition animation (see [Lock screen](#lock-screen)).

The action bar is not connected to the `NavController` (no `setupActionBarWithNavController`), so there is no Up arrow; back navigation is the system Back button. Fragments return to the previous screen with `requireActivity().onBackPressed()`, except that deleting an entry in `DayEditFragment` pops back to `DayFragment` (`navController.popBackStack(R.id.DayFragment, false)`).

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
    MainActivity -. "MainActivity.onStart while locked<br/>(relock mode, on top of any screen)" .-> Lock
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

All fragments observe `LiveData` with `getViewLifecycleOwner()` (`MonthFragment` in `onCreateView`, the others in `onViewCreated`), so observers are removed with the view.

- **[MonthFragment](../app/src/main/java/androidsamples/java/DigitalDiary/MonthFragment.java)**: lists folders (`getAllGroups()`) in a `RecyclerView` (item layout `fragment_entry_month.xml`). FAB → `onMonthAdded(randomUUID, false)`. Item tap → `onMonthSelected(folderId)`. Pencil icon → `monthAddedAction(folderId, true)`. Delete icon → confirm, then `deleteGroup(folderId)`. Overflow menu ([fragment_months_list.xml](../app/src/main/res/menu/fragment_months_list.xml)): Export Data, Import Data, Delete Data.
- **[MonthPicker](../app/src/main/java/androidsamples/java/DigitalDiary/MonthPicker.java)**: a year field and twelve month buttons. The year field starts at the current year; in edit mode it is replaced with the folder's year when the folder first loads (not when the view is being restored, so typed text survives rotation). Tapping a month parses the year (a non-numeric value or one outside 1-9999 shows "Enter a valid year"; an empty field keeps the default) and either inserts a new folder row (`edit == false`; the `id` argument is ignored and a new `DiaryEntry` gets its own random ID) or updates the loaded folder's month and year (`edit == true`; ignored until the folder has loaded), then goes back.
- **[DayFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DayFragment.java)**: loads the folder row to show its title (`txt_grp`) and lists `getAllEntriesOfGroup(group)` (item layout `fragment_entry.xml`). FAB → `addEntryAction(randomUUID, false, group)`. Item tap → `onEntrySelected(entryId)`. Per-item delete icon and a toolbar "delete folder" action (ignored until the folder row has loaded).
- **[DayViewFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DayViewFragment.java)**: read-only view of one entry. Toolbar edit action → `DayEditFragment` with `edit = true` and the entry's group (ignored until the entry has loaded).
- **[DayEditFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DayEditFragment.java)**: description and text fields, date button, Save button, toolbar delete action. For a new entry (`edit == false`) it creates a `DiaryEntry` in `onCreate` and sets its group; `onViewCreated` defaults the date to today. For an existing entry it loads it through `AppViewModel.loadEntry`; Save and the date button stay disabled until it loads, and the form is filled only on the first load, so later `LiveData` emissions do not overwrite what the user is typing. The selected date is saved in the instance state, so it survives rotation and process death. Save calls `insert` (toast "Item added") or `update` (toast "Entry updated") and goes back. Delete in edit mode confirms, deletes and pops back to `DayFragment`; in add mode it just goes back.
- **[DatePickerFragment](../app/src/main/java/androidsamples/java/DigitalDiary/DatePickerFragment.java)**: a `DatePickerDialog` that opens on the date `DayEditFragment` currently shows (the entry's date when editing, today for a new entry; today if the static fields were never set). The chosen date is written to the **public static** fields `DayEditFragment.day/month/year`, and the button text is updated by finding `R.id.btn_entry_date` in the activity's view hierarchy.

## Lock screen

Implementation: [LockScreenActivity.java](../app/src/main/java/androidsamples/java/DigitalDiary/LockScreenActivity.java), [AppLock.java](../app/src/main/java/androidsamples/java/DigitalDiary/AppLock.java) and [activity_lock_screen.xml](../app/src/main/res/layout/activity_lock_screen.xml).

### The PIN pad

- The layout is a black `ConstraintLayout` with seven transparent buttons. `lock_btn1`-`lock_btn6` are 30% x 30% zones: 1 top-left, 2 top-right, 3 middle-left, 4 middle-right, 5 bottom-left, 6 bottom-right. `lock_check` is a full-height strip, 20% of the width, in the centre.
- Each zone appends its digit to an in-memory string. Tapping `lock_check` compares the string with the constant `PASSWORD` (a five-digit string in the source).
- Match: `AppLock.markUnlocked()`, toast "Welcome Back", fade transition, then depending on the mode (below) either start `MainActivity` or just `finish()`.
- Mismatch: clear the string, increment a counter, toast "Incorrect Password". On the third failure, `finishAffinity()`, which finishes the lock screen and every activity below it in the task (including `MainActivity` in relock mode). The app stays locked.

### Two modes

| Mode | Started by | On correct PIN | Back |
|---|---|---|---|
| Launch (default) | The launcher icon (`MAIN`/`LAUNCHER`) | Starts `MainActivity` with `FLAG_ACTIVITY_NEW_TASK \| FLAG_ACTIVITY_CLEAR_TASK`, removing the lock screen from the back stack | Default: closes the lock screen |
| Relock (`EXTRA_RELOCK = true`, built by `LockScreenActivity.newRelockIntent`) | `MainActivity.onStart()` when `AppLock.isLocked()` | `finish()`, uncovering `MainActivity` and its back stack, so the user is back on the screen they left | An `OnBackPressedCallback` calls `moveTaskToBack(true)`, so Back hides the app instead of revealing the diary |

### When the app locks (`AppLock`)

`AppLock` holds a static, in-memory `locked` flag. Nothing is persisted.

- A new process starts **locked**. This covers a normal launch and Android recreating `MainActivity` straight from Recents after the process was killed: `MainActivity.onStart()` sees the flag and shows the relock screen.
- `AppLock.init()` (from `DiaryApplication.onCreate()`) adds an observer to `ProcessLifecycleOwner` (dependency `androidx.lifecycle:lifecycle-process:2.9.0`). When the app's last visible activity stops, the app is locked again. `ProcessLifecycleOwner` waits about 700 ms before reporting this, so a rotation does not lock. Screen-off stops the activity too, so it also locks.
- `ProcessLifecycleOwner` reports "foreground" from the first activity's `super.onStart()`, which runs before `MainActivity.onStart()` checks `isLocked()`.

Deliberate trips to another app: `MonthFragment.requestStoragePermission()` calls `AppLock.skipNextLock()` before opening the system "All files access" page (Android 11+), so returning from Settings does not ask for the PIN. The skip is used up the next time the app comes to the foreground. If the user stayed away longer than `AppLock.SKIP_LOCK_MAX_AWAY_MS` (2 minutes), the app locks anyway. If neither Settings intent could be opened, `AppLock.cancelSkipNextLock()` withdraws the request so the next ordinary trip to the background still locks. The Android 10-and-below runtime permission dialog does not call `skipNextLock()`; it normally only pauses the activity, so the app does not go to the background.

### Where the password is stored

Only as a string literal in `LockScreenActivity`. There is no settings screen, no hashing and no persistent storage; changing it means editing the constant and rebuilding.

### Security weaknesses

Fixed in v2.0: `MainActivity` was exported with a `VIEW` intent filter (so `adb shell am start` or another app could open it without the PIN), and the lock was never shown again after the app returned from the background. `MainActivity` is now `android:exported="false"` with no intent filter, and `AppLock` re-locks as described above.

Still open:
1. The passcode is in plain text in the source and in the APK, where decompiling recovers it trivially.
2. The failed-attempt counter is an instance field, reset whenever the lock screen is recreated, and three failures only close the app, so the limit does not slow down guessing. Only digits 1-6 exist.
3. No `FLAG_SECURE`: the Recents thumbnail is taken as the app leaves the foreground, before the lock screen is shown, so it can show diary text; screenshots and screen recording are also allowed.
4. The Room database is plain SQLite in app-private storage, and `android:allowBackup="true"` with an empty [backup_descriptor.xml](../app/src/main/res/xml/backup_descriptor.xml) means it is included in device backups. Exported files are written to shared storage in plain text.

If the lock is meant to protect anything, the next fixes are: store a salted hash of a user-chosen PIN (or use `BiometricPrompt` / device credentials); set `FLAG_SECURE` on `MainActivity`'s window; add a real lockout delay after failures; exclude the database from backups or encrypt it.

## Export / import

The UI and file access are in `MonthFragment` (`exportCSV()`, `importCSV()`, `checkStoragePermission()`, `requestStoragePermission()`). The file format, parsing and validation are in [DiaryBackup.java](../app/src/main/java/androidsamples/java/DigitalDiary/DiaryBackup.java), which has no Android dependencies and is covered by `DiaryBackupTest`. The background work is in `DiaryRepository.exportEntries()` / `importEntries()`.

### File location

`Environment.getExternalStorageDirectory() + "/DigitalDiary/diary.csv"`, i.e. `/sdcard/DigitalDiary/diary.csv` on most devices, read and written as UTF-8. Export creates the folder if needed and overwrites the file.

### Current format (v2.0)

Standard CSV written by opencsv's `CSVWriter` (`DiaryBackup.write`): a header row, then one row per `diary_table` row (folders and entries alike). Every field is quoted, quotes inside a field are doubled, and commas, newlines and any other text are kept verbatim inside the quotes. Records end with `\n`.

```
"day","month","year","id","group","desc","text"
"1","0","2021","<uuid>","843e44ed-6e97-4930-858f-12ead8dea0bf","",""
"14","0","2021","<uuid>","<folder uuid>","Title","Body, with ""quotes""
and newlines"
```

- Column order is fixed by `DiaryBackup.HEADER`: `day`, `month` (0-based), `year`, `id`, `group`, `desc`, `text`.
- A `null` `desc` or `text` is written as an empty string, a `null` `group` as an empty field.
- On reading, `\r\n` line ends and a leading UTF-8 byte order mark are accepted (for files re-saved by a spreadsheet or Windows editor); a carriage return inside a field is read back as `\n`. Reading uses `RFC4180Parser`, which matches the writer's quote doubling (opencsv's default parser would treat backslashes as escapes).

### Legacy format (v1.0, read-only)

Files exported by v1.0 have no header and no record separator; every field of every row is followed by the literal delimiter `==>>`, with nothing escaped:

```
day==>>month==>>year==>>id==>>group==>>desc==>>text==>>day==>>month==>>...
```

`DiaryBackup.read` picks the format from the start of the file: `day,` or `"day",` means the current format, anything else is treated as legacy. A legacy file must split into a multiple of seven fields followed by an empty (or whitespace-only) tail. Legacy text that itself contained `==>>` is ambiguous; such files usually fail validation and are rejected. v2.0 never writes this format.

### Validation

`DiaryBackup.read` parses the whole file before returning and throws `BackupFormatException` at the first bad row, naming the row. Each row needs exactly 7 fields; `day` 1-31, `month` 0-11 and `year` 1-9999 as integers; `id` a 36-character UUID; `group` a UUID or empty. An empty file or a header-only file gives an empty list.

### Export flow

Menu → confirmation → permission check → `AppViewModel.exportEntries(sink, callback)`. On the repository executor, `DiaryEntryDAO.getAllEntriesNow()` reads every row once, and the sink creates the folder, calls `DiaryBackup.write` through a UTF-8 `OutputStreamWriter` into `diary.csv.tmp`, then renames it over `diary.csv`, so a failed export never leaves a truncated file in place of the previous backup. `MonthPicker` only accepts folder years 1-9999, the same range import checks. The callback runs on the main thread and shows "Data exported to DigitalDiary/diary.csv" or "Export failed: ..." (the error is also logged).

### Import flow

Menu → confirmation → permission check → `AppViewModel.importEntries(source, callback)`. On the repository executor:

1. The source checks the file exists (`FileNotFoundException` otherwise) and calls `DiaryBackup.read` on it. If any row is invalid, nothing is inserted.
2. `DiaryEntryDAO.insertAllIgnoringConflicts(entries)` inserts every row in one transaction with `OnConflictStrategy.IGNORE`, keeping each row's original `id` and `group` so entries stay linked to their folders. A row whose `id` already exists is skipped; the existing row is left as it is.
3. The repository counts the rows that were actually inserted and posts an `ImportResult(added, skipped)` to the main thread.

The toast reads "Data imported: N added" plus ", M already present" when anything was skipped. Errors give "Backup file not found. ...", "Import failed, nothing was imported. The backup file is not valid: ..." or, for anything else, "Import failed, nothing was imported: ..." (only that last case is logged, with its stack trace). The file's contents are not logged.

Import does not clear existing data and does not update rows that already exist, so importing a backup over a diary that has since been edited keeps the edited versions.

If you change the format, append new columns to `DiaryBackup.HEADER`, `toRow` and `parseRow`, and keep accepting the older header and the legacy format so existing backups still load.

### Storage permission flow

Manifest permissions: `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="29"`), `MANAGE_EXTERNAL_STORAGE`.

```
Export/Import menu item -> confirmation dialog -> Yes
  checkStoragePermission()
    API 30+ (Android 11+):  Environment.isExternalStorageManager()
    API 21-29:              READ_ and WRITE_EXTERNAL_STORAGE both granted
  granted     -> exportCSV() / importCSV()
  not granted -> requestStoragePermission()
    API 30+:  AppLock.skipNextLock()
              launch Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION ("package:" URI)
              (falls back to ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, the all-apps list, if that throws;
               if both throw: AppLock.cancelSkipNextLock() and a toast asking the user to allow it in Settings)
              via activityResultLauncher (StartActivityForResult)
    API 21-29: legacyPermissionLauncher (RequestMultiplePermissions) for READ_ and WRITE_EXTERNAL_STORAGE
  on return (both cases): checkStoragePermission() again, ignoring the result code
    granted     -> toast "Permission granted. Tap Export/Import again."
    not granted -> toast "Storage permission is required to export or import data."
```

The export or import does not continue by itself after the permission is granted; the user taps the menu item again. The Settings screen usually returns `RESULT_CANCELED` even when access was granted, which is why the permission is re-checked instead of trusting the result code.

Caveats:
- Google Play allows `MANAGE_EXTERNAL_STORAGE` only for a narrow set of app types, so a Play release would need a different approach: the Storage Access Framework (`ActivityResultContracts.CreateDocument` / `OpenDocument`), which needs no storage permission.
- The manifest does not set `android:requestLegacyExternalStorage`, so on Android 10 (API 29) scoped storage applies and direct `File` access to the shared-storage root is likely to fail (for example "Export failed: Unable to create the DigitalDiary folder").

## Threading

- **Writes** (`insert`, `update`, `delete`, `deleteGroup`, `deleteAll`) go through `DiaryRepository`, which submits them to a private `Executors.newSingleThreadExecutor()`. They run in submission order, off the main thread, and the call returns immediately with no completion callback.
- **Backup export/import** (`exportEntries`, `importEntries`) run on the same executor, so they are ordered after any write submitted before them. All their work runs there: the one-shot read or the transactional insert, the file I/O, and `DiaryBackup` encoding or parsing. Their outcome is posted to the main thread through `DiaryRepository.ResultCallback` (`onSuccess` / `onError`), using a `Handler` on the main looper. `MonthFragment` shows the result toast with the application context, so it still appears if the user has left the screen.
- **Reads** return `LiveData` from Room. Room runs the query on its own background executor and delivers results on the main thread; it re-delivers whenever `diary_table` changes, which is how lists refresh after a write.
- **Exceptions:** export/import catch every exception and report it through `onError`. Exceptions thrown by the plain write methods are not caught and terminate the app.
- **On the main thread:** in-memory sorting of the lists (`entryCompare`).
- **Observer lifecycles:** fragments observe with `getViewLifecycleOwner()`, so observers are removed when the fragment's view is destroyed (for example when navigating to the next screen) and never update a stale view.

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
| `AppLockTest` (6 tests) | [app/src/test/...](../app/src/test/java/androidsamples/java/DigitalDiary/AppLockTest.java) | JVM. Drives `AppLock`'s package-private `onAppBackgrounded(nanos)` / `onAppForegrounded(nanos)` hooks directly (no `ProcessLifecycleOwner`): starts locked, re-locks after a trip to the background, `skipNextLock()` covers one short trip but not one longer than `SKIP_LOCK_MAX_AWAY_MS`, and `cancelSkipNextLock()` restores normal locking. |
| `DiaryBackupTest` (17 tests) | [app/src/test/...](../app/src/test/java/androidsamples/java/DigitalDiary/DiaryBackupTest.java) | JVM. Round-trips tricky text (commas, quotes, newlines, `==>>`), checks the header row and `null` handling, reads unquoted / CRLF / BOM files and the legacy `==>>` format, and checks that bad files (random text, wrong header, wrong field count, bad numbers or UUIDs, unterminated quote, one bad row among good ones) are rejected. |
| `ExampleUnitTest` (1 test) | [app/src/test/...](../app/src/test/java/androidsamples/java/DigitalDiary/ExampleUnitTest.java) | Template placeholder (`2 + 2 == 4`). |
| `DayEditFragmentTest` | [app/src/androidTest/...](../app/src/androidTest/java/androidsamples/java/DigitalDiary/DayEditFragmentTest.java) | Despite the name, launches `DayFragment` in a `FragmentScenario`, clicks the FAB and expects the `TestNavHostController` to be at `DayEditFragment`. Compiles (`assembleDebugAndroidTest`) but **fails at runtime**: `DayFragment` requires the `group` argument (none is passed), `onAttach` casts the host activity to `DayFragment.Callbacks` (the scenario's empty activity does not implement it), and navigation goes through the static `MainActivity.navController` rather than the test controller. |

Test dependencies (in [app/build.gradle](../app/build.gradle)): JUnit 4.13.2, AndroidX Test ext-junit, Espresso, `fragment-testing` (as `debugImplementation`), `navigation-testing`, `arch core-testing`.

All 24 JVM tests pass with `./gradlew testDebugUnitTest`. `DiaryBackup` and `AppLock` were written without Android dependencies in their logic so they can be tested this way; keep it that way when changing them.

Good next tests to add: `entryCompare` and `MainActivity.getSuperscript` as JVM unit tests; a Room in-memory database test for `DiaryEntryDAO` (`deleteGroup` and `insertAllIgnoringConflicts` especially); fixing `DayEditFragmentTest`.

## How to make common changes

### Add a field to entries
1. Add a private field with `@ColumnInfo(name = "...")` and a getter and setter to `DiaryEntry`. Give it a sensible default in the constructor.
2. Follow [Database version and schema changes](#database-version-and-schema-changes): bump the version, add a `Migration`, register it in `DiaryRepository`.
3. UI: add a view to `fragment_day_edit.xml` and read/write it in `DayEditFragment.updateUI()` and `saveEntry()`. Show it in `fragment_day_view.xml` / `DayViewFragment.updateUI()` and, if wanted, in the list row (`fragment_entry.xml`, `DayFragment.EntryViewHolder.bind`).
4. Export/import: to back the field up, append a column to `DiaryBackup.HEADER`, `DiaryBackup.toRow` and `DiaryBackup.parseRow`. `read` currently requires the exact seven-column header and exactly seven fields per row, so make it also accept the old header (filling the new field with its default) and keep the legacy reader at seven fields, or existing backups will stop loading. Add cases to `DiaryBackupTest`.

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
- opencsv 5.x would remove the commons-text and commons-beanutils advisories. `DiaryBackup` uses `CSVWriter`, `CSVReaderBuilder`, `CSVReader` and `RFC4180Parser`; after upgrading, check that `DiaryBackupTest` still passes (5.x changed some exception types, for example `readNext()` can throw `CsvValidationException`) and that the `commons-logging` exclusion still applies.
- Verify with `./gradlew clean assembleDebug testDebugUnitTest assembleDebugAndroidTest lintDebug`.

### Change the passcode
Edit the `PASSWORD` constant in `LockScreenActivity`. Only digits 1-6 can be entered. See [Lock screen](#lock-screen) for why this is not real protection.

### Open another app's screen without re-locking
Going to another app (system Settings, a file picker, a share sheet) sends this app to the background, so it locks and the user has to enter the PIN on return. If that is unwanted for a flow you add, call `AppLock.skipNextLock()` just before starting the other activity, and `AppLock.cancelSkipNextLock()` if starting it fails, as `MonthFragment.requestStoragePermission()` does. The skip covers one trip of up to `AppLock.SKIP_LOCK_MAX_AWAY_MS`.

## Known bugs and quirks

Found while reading the code. The import crash, wrong dialog text, null dereferences on early taps, folder-year pre-fill, date picker start date, save toast, observer leaks, exported `MainActivity` and missing re-lock were fixed in v2.0 (see the [README changelog](../README.md#changelog)). These remain:

- **Import never updates existing rows.** `insertAllIgnoringConflicts` skips IDs that already exist, so a backup cannot restore an older version of an entry that is still in the database.
- **Editing a folder** updates only the folder row, so its entries keep their old month and year.
- **Entry dates are not tied to their folder.** New entries default to today, and the date picker accepts any date, so an entry can show under a folder for a different month.
- **Delete toasts show raw UUIDs.** Deleting a folder (from the folder list or from `DayFragment`) shows "<uuid> deleted" rather than the folder's name.
- **Duplicate DAO queries.** `getAllGroups` and `getAllEntriesOfGroup` run identical SQL.
- **Duplicated constant.** The root sentinel UUID is hard-coded in both `DiaryEntry` and `MainActivity.grp`, and `DiaryRepository.getAllGroups()` reaches into `MainActivity` for it.
- **Unused code.** `entryCompare.month` (a `HashMap`) is never used; the `edit` argument of `DatePickerFragment` is never read; `DiaryRepository.getAllEntries()` (`LiveData` of the whole table) has no caller in the UI; an orphaned `@SuppressLint("StaticFieldLeak")` sits on `MonthFragment.onCreate`.
- **`@RequiresApi(Q)` on `MainActivity.onCreate`** does not match `minSdk 21`. It is only an annotation and has no runtime effect, but it misleads lint.
- **Static UI state.** `MainActivity.navController` and `DayEditFragment.day/month/year` are static fields; `DatePickerFragment` updates another fragment's button by looking it up in the activity's view hierarchy.
- **Lock screen weaknesses** (hard-coded PIN, no real lockout, no `FLAG_SECURE`, unencrypted database included in backups). See [Lock screen](#lock-screen).
