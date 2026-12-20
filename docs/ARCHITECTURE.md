# Digital Diary architecture and developer guide

This guide describes how the app is built so that it can be changed safely. It describes version 4.0 of the app. Build instructions are in the [README](../README.md); the PIN, lockout, screen protection and backup encryption are specified in [SECURITY.md](SECURITY.md), which this guide links to rather than repeats.

All Java sources are in one package, `io.github.satyanshs.digitaldiary`, under [app/src/main/java/io/github/satyanshs/digitaldiary/](../app/src/main/java/io/github/satyanshs/digitaldiary/). Class names below refer to files in that folder.

Words: the database and the code say **folder** (a month row) and **entry** (a day entry). The UI says **month** and **entry**.

## Contents

- [Layers](#layers)
- [Data model](#data-model)
- [Database version and migrations](#database-version-and-migrations)
- [DAO, repository and ViewModel methods](#dao-repository-and-viewmodel-methods)
- [Screens and navigation](#screens-and-navigation)
- [Lock screen and first-run setup](#lock-screen-and-first-run-setup)
- [Backup export and import](#backup-export-and-import)
- [Dictation](#dictation)
- [Theming](#theming)
- [Resource naming conventions](#resource-naming-conventions)
- [Threading](#threading)
- [Tests](#tests)
- [How to make common changes](#how-to-make-common-changes)
- [Known quirks](#known-quirks)

## Layers

```mermaid
flowchart TD
    subgraph Activities
        Lock["LockScreenActivity<br/>(launcher, stealth PIN pad)"]
        Setup["PinSetupActivity<br/>(first run)"]
        Main["MainActivity<br/>(toolbar + NavHostFragment,<br/>BackupHost)"]
    end
    subgraph Screens["Fragments and sheets (nav_graph.xml)"]
        UI["MonthFragment, MonthPickerSheet, DayFragment,<br/>DayViewFragment, DayEditFragment, SettingsFragment"]
        Helpers["NavHelper, Dialogs, DateLabels, ThemePrefs"]
    end
    subgraph Security["Lock and PIN"]
        AppLock["AppLock<br/>(ProcessLifecycleOwner)"]
        PinFlows["PinFlows"]
        PinUI["PinSheet, SecurityQuestionSheet,<br/>PinPadView, PinEntryViews, QuestionForm"]
        PinManager["PinManager<br/>CredentialHasher, PinRules,<br/>LockoutPolicy, PinBuffer"]
        Env["SecurityEnv<br/>(KeyValueStore, Clock)"]
        Prefs[("security_prefs<br/>SharedPreferences")]
    end
    subgraph Backup["Encrypted backup"]
        BackupFlows["BackupFlows"]
        Controller["BackupController<br/>(SAF pickers, sheets, toasts)"]
        BVM["BackupViewModel"]
        Files["BackupFiles<br/>BackupCrypto, DiaryBackup"]
    end
    subgraph Data["Data"]
        VM["AppViewModel"]
        Repo["DiaryRepository<br/>(singleton, write executor)"]
        DB["DiaryRoomDatabase<br/>digital_diary.db"]
        DAO["DiaryEntryDAO"]
        Entity["DiaryEntry, FolderSummary,<br/>DiaryTypeConverters"]
    end
    App["DiaryApplication.onCreate()"]
    SecExec["SecurityExecutor<br/>(background thread)"]

    App --> Repo
    App --> AppLock
    App --> Helpers
    Lock --> PinManager
    Lock --> Setup
    Lock --> Main
    Setup --> PinManager
    Main -- "onStart: locked?" --> AppLock
    Main --> UI
    UI --> VM
    UI --> Helpers
    UI -- "SettingsFragment" --> PinFlows
    UI -- "SettingsFragment" --> BackupFlows
    PinFlows --> PinUI
    PinUI --> PinManager
    PinManager --> Env
    Env --> Prefs
    PinUI --> SecExec
    Lock --> SecExec
    BackupFlows -- "via BackupHost" --> Controller
    Controller --> BVM
    Controller -- "launchExternal" --> AppLock
    BVM --> Files
    BVM --> SecExec
    BVM -- "exportEntries / importEntries" --> Repo
    VM --> Repo
    Repo --> DB
    DB --> DAO
    DAO --> Entity
```

Every class, by area:

| Area | Class | Role |
|---|---|---|
| Start-up | `DiaryApplication` | `Application` subclass (manifest `android:name`). `onCreate` calls `DiaryRepository.init`, `AppLock.init` and `ThemePrefs.applySaved`. |
| Activities | `LockScreenActivity` | Launcher. Stealth PIN pad; first run hands over to `PinSetupActivity`. See [Lock screen](#lock-screen-and-first-run-setup). |
| | `PinSetupActivity` | First-run setup (welcome, choose and confirm PIN, practice, security question, done). Not exported. |
| | `MainActivity` | Hosts the toolbar and the `NavHostFragment`; re-shows the lock screen in `onStart` when locked; implements `BackupHost`. Not exported. |
| Screens | `MonthFragment` | Home: list of months with entry counts. |
| | `MonthPickerSheet` | Bottom sheet: create a month or change one's month/year. |
| | `DayFragment` | Entries of one month; swipe/long-press delete with Undo. |
| | `DayViewFragment` | Read-only entry. |
| | `DayEditFragment` | Entry editor. |
| | `SettingsFragment` | `PreferenceFragmentCompat` on `res/xml/settings.xml`. |
| UI helpers | `NavHelper` | Guarded `navigate`, Snackbar messages for the previous screen, Snackbars tied to a view's lifecycle, dynamic toolbar titles. |
| | `Dialogs` | Material alert dialog builders (`builder`, `destructive`) and `show`, which marks the window secure. |
| | `DateLabels` | Localised date labels and `MaterialDatePicker` UTC conversions. Pure Java. |
| | `ThemePrefs` | Theme setting (System default / Light / Dark) mapped to `AppCompatDelegate` night modes. |
| | `ColourTheme` | Enum of colour palettes: stored value, label, overlay style; `fromValue` falls back to Indigo. |
| | `ColourThemeSheet`, `ThemeSwatchView` | Bottom sheet that picks a colour theme; each row draws a preview of the palette. |
| | `DictationController` | `@RequiresApi(33)` wrapper around the on-device `SpeechRecognizer` in a segmented session. |
| | `DictationText` | Where a dictated phrase goes, with spacing and capitals. Pure Java. |
| | `SecureListPreferenceDialog` | Material 3, `FLAG_SECURE` replacement for the Theme `ListPreference` dialog. |
| Data | `DiaryEntry` | The one Room entity (`diary_table`), holding both month folders and entries. |
| | `FolderSummary` | Query result: a folder row (`@Embedded`) plus `entryCount`. Not a table. |
| | `DiaryEntryDAO` | Room DAO. |
| | `DiaryRoomDatabase` | `@Database(version = 1, exportSchema = false)`. |
| | `DiaryTypeConverters` | `UUID` ⇄ TEXT. |
| | `DiaryRepository` | Singleton; builds the database, runs writes and backup DB work on a single-thread executor. |
| | `AppViewModel` | Thin pass-through to the repository; each screen gets its own instance. |
| | `EntryDateComparator` | Sorts entries by year, month, day (oldest first). |
| App lock | `AppLock` | Process-wide locked flag driven by `ProcessLifecycleOwner`; `launchExternal` for the file pickers. |
| PIN logic (pure Java except `get`) | `PinManager` | Set, verify, change and reset the PIN and security question, with persisted lockouts. |
| | `CredentialHasher` | Salted PBKDF2 records for the PIN and answer. |
| | `PinRules` | Rules for a new PIN (5-12 digits, 1-6, no repeats or runs). |
| | `LockoutPolicy` | Failures → wait tables for PIN and answer. |
| | `PinBuffer` | Typed digits in a wipeable `char[]`. |
| | `KeyValueStore`, `Clock` | Interfaces that keep `PinManager` free of Android types. |
| | `SecurityEnv` | Android implementations: private `SharedPreferences` (`security_prefs`) and `SystemClock`. |
| PIN UI | `PinFlows` | Public entry points: `showChangePin`, `showChangeSecurityQuestion`, `requirePin`. |
| | `PinSheet` | Bottom sheet with a visible keypad: verify, or change PIN. |
| | `SecurityQuestionSheet` | Bottom sheet: edit the question (after a PIN check) or recover a forgotten PIN. |
| | `PinPadView` | Custom view: keypad in `MODE_STEALTH`, `MODE_PRACTICE` or `MODE_VISIBLE`, with TalkBack virtual buttons. |
| | `PinEntryViews`, `QuestionForm` | View holders for `view_pin_pad_entry.xml` and `sheet_security_question_form.xml`. |
| | `SecureTaskViewModel` | Base ViewModel that runs one slow task on `SecurityExecutor` and publishes its outcome as `LiveData`. |
| | `SecurityText` | Shared toasts and duration text ("5 min"). |
| Backup | `BackupFlows` | Public entry points: `startExport`, `startImport` (the Activity must implement `BackupHost`). |
| | `BackupHost` | Interface: `getBackupController()`. |
| | `BackupController` | File pickers (Storage Access Framework), sheets, dialogs and result toasts. Created in `MainActivity.onCreate`. |
| | `BackupViewModel` | Activity-scoped state machine and background work of export and import. |
| | `BackupPasswordSheet` | Backup password sheet (export: password + confirm; import: one field). |
| | `BackupConfirmDialog` | "Unencrypted older backup" confirmation. |
| | `BackupProgressDialog` | Non-cancellable progress dialog. |
| | `BackupFiles` | Entries ⇄ file bytes: gzip + encrypt, size caps, plain CSV/legacy reading. Pure Java. |
| | `BackupCrypto` | The `.ddbackup` v1 container (PBKDF2 + AES-256-GCM). Pure Java. |
| | `DiaryBackup` | The CSV payload (v2 header format, legacy `==>>` reader, validation). Pure Java. |
| | `BackupException` | Failure reasons (`NOT_A_BACKUP`, `WRONG_PASSWORD`, `DAMAGED`, ...). |
| Screen protection | `SecureWindows` | Sets `FLAG_SECURE` on an Activity or dialog window (unless `BuildConfig.SECURE_WINDOWS` is false). |
| | `SecureBottomSheet` | Base of the security sheets: secure, fully expanded, not draggable, optional dark theme. |
| | `SecureDialogFragment` | Base of the backup dialogs: secure window. |
| Threads | `SecurityExecutor` | One background thread (`DigitalDiary-security`) for hashing and decryption, results on the main thread. |

## Data model

### `DiaryEntry` (table `diary_table`)

| Java field | Column | Type in DB | Default (constructor) | Meaning |
|---|---|---|---|---|
| `mId` (public, `@PrimaryKey`, `@NonNull`) | `id` | TEXT (UUID) | `UUID.randomUUID()` | Row ID |
| `mGroup` | `group` | TEXT (UUID) | `DiaryEntry.FOLDER_GROUP` | `FOLDER_GROUP` for a month folder; the folder's `id` for an entry |
| `mText` | `text` | TEXT | `""` | Entry text (empty for folders) |
| `mDesc` | `desc` | TEXT | `""` | Entry Title (empty for folders) |
| `mDay` | `day` | INTEGER | `1` | Day of month, 1-31 |
| `mMonth` | `month` | INTEGER | `0` | Month, **0-based** (`0` = January, as in `java.util.Calendar`) |
| `mYear` | `year` | INTEGER | `2021` | Year |

`group` is an SQL keyword, so the DAO queries quote it with backticks. Accessors are `getId`/`setId`, `getGroup`/`setGroup`, `getDesc`, `getText`, `getDay`, `getMonth`, `getYear` and their setters.

### Folders and entries share one table

There is no folder table. The hierarchy lives in the `group` column:

- A **month folder** is a row whose `group` is the sentinel `DiaryEntry.FOLDER_GROUP` (`843e44ed-6e97-4930-858f-12ead8dea0bf`). Only `month` and `year` matter. A new `DiaryEntry()` is a folder by default; `MonthPickerSheet` relies on that.
- An **entry** is a row whose `group` is its folder's `id`. `DayEditFragment` calls `setGroup(folderId)` on new entries.

Never change the sentinel: it is stored in every existing row and every backup file.

`UUID` fields are stored as their canonical TEXT form through `DiaryTypeConverters`. Existing databases and backup files depend on this representation.

Ordering: only `getFolderSummaries` sorts in SQL (newest month first). `DayFragment` sorts a month's entries in memory with `EntryDateComparator` (oldest first).

## Database version and migrations

- Database file: **`digital_diary.db`** (`DiaryRepository.DATABASE_NAME`). It was `digital_diary_table` under the old app ID; the new app ID is a fresh install, so the rename lost nothing. Do not rename it again without code that moves the old file, or Room will open a new, empty database.
- Schema **version 1**, never migrated. `exportSchema = false`, so there is no schema JSON in the repo.
- `DiaryRepository` builds the database with `Room.databaseBuilder(...).build()`: no `addMigrations(...)` and no `fallbackToDestructiveMigration()`.

Consequences:
- Changing the entity without bumping `version` makes Room throw at start-up (schema hash mismatch).
- Bumping `version` without a `Migration` makes Room throw (no migration path). Do not add `fallbackToDestructiveMigration()`: it would wipe every diary on upgrade.

Procedure for a schema change:
1. Edit `DiaryEntry`.
2. Increase `version` in `@Database` on `DiaryRoomDatabase`.
3. Write a `Migration` for the step and register it in `DiaryRepository` with `.addMigrations(...)` before `.build()`:
   ```java
   static final Migration MIGRATION_1_2 = new Migration(1, 2) {
       @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
           db.execSQL("ALTER TABLE diary_table ADD COLUMN mood INTEGER NOT NULL DEFAULT 0");
       }
   };
   ```
4. Recommended: set `exportSchema = true`, add `annotationProcessorOptions { arguments += ["room.schemaLocation": "$projectDir/schemas".toString()] }` under `defaultConfig.javaCompileOptions` in [app/build.gradle](../app/build.gradle), and commit the generated JSON so later migrations can be tested.
5. Update the backup payload if the field should be backed up (see [Add a field to entries](#add-a-field-to-entries)).
6. Test the upgrade on a device that already has version-1 data, not only on a fresh install.

`FolderSummary` is a query result, not a table, so changing it does not change the schema.

## DAO, repository and ViewModel methods

`AppViewModel` → `DiaryRepository` → `DiaryEntryDAO`. Writes are fire-and-forget on the repository executor (no completion callback); reads are Room `LiveData`.

| `AppViewModel` | `DiaryRepository` | `DiaryEntryDAO` (SQL) | Used by |
|---|---|---|---|
| `insert(entry)` | `insert` (executor) | `@Insert` (ABORT on duplicate id) | `MonthPickerSheet` (new folder), `DayEditFragment` (new entry), `DayFragment` (Undo) |
| `update(entry)` | `update` (executor) | `@Update` | `MonthPickerSheet` (change month), `DayEditFragment` |
| `delete(entry)` | `delete` (executor) | `@Delete` (one row, no cascade) | `DayFragment`, `DayViewFragment`, `DayEditFragment` |
| `deleteFolder(id)` | `deleteFolder` (executor) | ``DELETE ... WHERE `group` = :folderId OR id = :folderId`` | `MonthFragment`, `DayFragment` |
| `deleteAll()` (package-private) | `deleteAll` (executor) | `DELETE FROM diary_table` | `SettingsFragment` |
| `getEntry(id)` | `getEntry` | `WHERE id = :id` | `DayFragment` (folder row), `DayViewFragment`, `DayEditFragment`, `MonthPickerSheet` |
| `getEntriesInFolder(id)` | `getEntriesInFolder` | ``WHERE `group` = :folderId`` | `DayFragment` |
| `getAllFolders()` | `getAllFolders` | `getAllFolders(FOLDER_GROUP)`, same SQL | `MonthPickerSheet` ("already exists" check) |
| `getFolderSummaries()` | `getFolderSummaries` | folders + `COUNT(*)` subquery, `ORDER BY year DESC, month DESC` | `MonthFragment`, `SettingsFragment` (delete-all counts) |
| `getAllEntries()` | `getAllEntries` | `SELECT * FROM diary_table` (`LiveData`) | no caller |
| `exportEntries(sink, cb)` | `exportEntries` (executor) | `getAllEntriesNow()` (blocking `List`) | `BackupViewModel` |
| `importEntries(source, cb)` | `importEntries` (executor) | `insertAllIgnoringConflicts(list)` (`IGNORE`, one transaction; `-1` per skipped row) | `BackupViewModel` |
| `loadEntry(id)`, `getEntryLiveData()` | | `switchMap` over `getEntry` | no caller (kept for compatibility) |

`DiaryRepository.getInstance()` throws `IllegalStateException` if `init` has not run. `AppViewModel` has only a no-arg constructor (default factory). Every screen uses its own instance (`new ViewModelProvider(this)`), and `getEntry` returns a new `LiveData` per call, so screens call it once in `onCreate` and keep the result.

`ResultCallback` (`onSuccess`/`onError`), `BackupSource`, `BackupSink` and `ImportResult(added, skipped)` are nested in `DiaryRepository`; callbacks run on the main thread.

## Screens and navigation

### Activities

[AndroidManifest.xml](../app/src/main/AndroidManifest.xml) declares three activities and one permission, `RECORD_AUDIO` (dictation), plus a `<queries>` entry for `android.speech.RecognitionService`. There is no `INTERNET` permission. `allowBackup="false"`; [data_extraction_rules.xml](../app/src/main/res/xml/data_extraction_rules.xml) and [backup_descriptor.xml](../app/src/main/res/xml/backup_descriptor.xml) exclude every domain.

| Activity | Exported | Theme | Role |
|---|---|---|---|
| `LockScreenActivity` | yes (`MAIN`/`LAUNCHER`) | `Theme.DigitalDiary.Stealth` | Stealth PIN pad; starts setup on first run. |
| `PinSetupActivity` | no | `Theme.DigitalDiary` | First-run setup. |
| `MainActivity` | no | `Theme.DigitalDiary` | Hosts [activity_main.xml](../app/src/main/res/layout/activity_main.xml): a `CoordinatorLayout` with an `AppBarLayout`/`MaterialToolbar` and the `NavHostFragment` (`R.id.nav_host_fragment`). |

`MainActivity.onCreate` sets `FLAG_SECURE`, creates the `BackupController` (it registers result launchers, so it must happen before `STARTED`), sets `SOFT_INPUT_ADJUST_RESIZE`, and calls `NavigationUI.setupActionBarWithNavController` with `monthFragment` as the only top-level destination. Up (`onSupportNavigateUp`) is routed through the back dispatcher, so screens that intercept Back (the editor's "Discard changes?") also intercept Up. `onStart` shows the lock screen when `AppLock.isLocked()`.

### Navigation graph

[nav_graph.xml](../app/src/main/res/navigation/nav_graph.xml), start destination `monthFragment`:

```mermaid
flowchart LR
    Month["monthFragment<br/>MonthFragment (start)"]
    Sheet{{"monthPickerSheet (dialog)<br/>MonthPickerSheet<br/>folderId: UUID? = null"}}
    Day["dayFragment<br/>DayFragment<br/>folderId: UUID"]
    View["dayViewFragment<br/>DayViewFragment<br/>entryId: UUID"]
    Edit["dayEditFragment<br/>DayEditFragment<br/>folderId: UUID, entryId: UUID? = null"]
    Settings["settingsFragment<br/>SettingsFragment"]

    Month -- openMonthAction --> Day
    Month -- editMonthAction --> Sheet
    Month -- openSettingsAction --> Settings
    Sheet -- "openMonthAction<br/>(popUpTo sheet, inclusive)" --> Day
    Day -- addEntryAction --> Edit
    Day -- editEntryAction --> Edit
    Day -- viewEntryAction --> View
    Day -- editMonthAction --> Sheet
    View -- editEntryAction --> Edit
```

| Destination | Class | Safe Args arguments | Actions |
|---|---|---|---|
| `monthFragment` (start, label `@string/app_name`) | `MonthFragment` | none | `openMonthAction` → `dayFragment`; `editMonthAction` → `monthPickerSheet`; `openSettingsAction` → `settingsFragment` |
| `monthPickerSheet` (`<dialog>`) | `MonthPickerSheet` | `folderId: UUID`, nullable, default `null` (null = create) | `openMonthAction` → `dayFragment`, `popUpTo` the sheet inclusive (closes the sheet) |
| `dayFragment` | `DayFragment` | `folderId: UUID` | `addEntryAction`, `editEntryAction` → `dayEditFragment`; `viewEntryAction` → `dayViewFragment`; `editMonthAction` → `monthPickerSheet` |
| `dayViewFragment` | `DayViewFragment` | `entryId: UUID` | `editEntryAction` → `dayEditFragment` |
| `dayEditFragment` | `DayEditFragment` | `folderId: UUID`; `entryId: UUID`, nullable, default `null` (null = new entry) | none |
| `settingsFragment` (label `@string/title_settings`) | `SettingsFragment` | none | none |

Fragment-to-fragment actions use `nav_enter` / `nav_exit` / `nav_pop_enter` / `nav_pop_exit`; the sheet actions have no animation. Destination labels become toolbar titles; `dayFragment` (the month) and `dayEditFragment` ("New entry" / "Edit entry") set their titles in code with `NavHelper.setTitle`.

The Safe Args plugin generates `*Args` and `*Directions` classes at build time (for example `MonthFragmentDirections.openMonthAction(folderId)`, `DayFragmentArgs.fromBundle(...).getFolderId()`). Optional arguments are set on the action object (`action.setFolderId(...)`, `action.setEntryId(...)`). Renaming an ID, action or argument renames these methods; rebuild after editing the graph.

### `NavHelper`

- `navigate(fragment, directions)` navigates only if the current destination has that action, so double taps or taps while a sheet is opening are ignored. All screens navigate through it.
- `postMessage(fragment, message)` (or `postMessage(fragment, destinationId, message)`) puts a message in the previous back-stack entry's `SavedStateHandle`; `showMessages(fragment, view)` (called in `onViewCreated` by `MonthFragment`, `DayFragment`, `DayViewFragment`) shows it as a Snackbar. Used for "Entry added", "Entry updated", "Entry deleted" and "March 2026 deleted".
- `snackbar(...)` builds a Snackbar that is dismissed when the fragment's view is destroyed.
- `setTitle(fragment, title)` sets the support action bar title.

Going back is `NavHostFragment.findNavController(this).popBackStack()`; deleting from the editor pops to `dayFragment` (skipping the deleted entry's view).

### Dialogs and sheets outside the graph

| Shown by | What | How |
|---|---|---|
| `MonthFragment`, `DayFragment`, `DayViewFragment`, `DayEditFragment`, `SettingsFragment` | Delete / discard / delete-all confirmations | `Dialogs.show(Dialogs.destructive(...))`: plain `AlertDialog`s, not restored after rotation |
| `MonthFragment`, `DayFragment` | Row menus (`menu_month_row`, `menu_entry_row`) | `PopupMenu` |
| `DayEditFragment` | Date picker | `MaterialDatePicker` in the child fragment manager (tag `datePicker`), re-attached after rotation |
| `SettingsFragment` | Theme choice | `SecureListPreferenceDialog` |
| `PinFlows` | `PinSheet`, `SecurityQuestionSheet` (EDIT) | Activity fragment manager; result via Fragment Result API (`PinFlows.RESULT_OK`) |
| `LockScreenActivity` | `SecurityQuestionSheet` (RECOVER) | Hold-to-recover on the pad |
| `BackupController` | `BackupPasswordSheet`, `BackupConfirmDialog`, `BackupProgressDialog` | Driven by `BackupViewModel.getState()` |

Toolbar menus are added with `MenuProvider` tied to the view lifecycle (`menu_month`: Settings; `menu_day`: Change month, Delete month; `menu_day_view`: Edit, Delete; `menu_day_edit`: Save, Delete).

### What each screen does

- **`MonthFragment`**: observes `getFolderSummaries()` into a `ListAdapter` (`item_month.xml`: badge, "March 2026", entry count). Row tap → `openMonthAction`; ⋮ or long press → Change month (`editMonthAction` with `folderId`) or Delete month (confirmation with the count, then `deleteFolder` and a Snackbar). The "New month" extended FAB → `editMonthAction()` (create). Gear → `openSettingsAction`. `shrinkFabOnScroll` collapses the FAB while scrolling down (shared with `DayFragment`).
- **`MonthPickerSheet`**: year field with ‹ › (1-9999) and a 4×3 grid of checkable month buttons (`item_month_button.xml`). Observes `getAllFolders()` to detect a month that already exists: in create mode the button turns into "Open" and opens it; in change mode Save is disabled. Create inserts a `new DiaryEntry()` and navigates with `openMonthAction`; Save updates the folder (its entries keep their dates) and dismisses. Selection survives rotation (instance state). Window secured in `onStart`.
- **`DayFragment`**: observes the folder row (title, empty-state text) and `getEntriesInFolder`, sorted with `EntryDateComparator`. Cards (`item_entry.xml`) show day, weekday, Title or "Untitled", preview, and the full date when the entry is outside the month. Tap → `viewEntryAction`; FAB / "Write first entry" → `addEntryAction`; long press → Edit (`editEntryAction`) / Delete; swipe left or right (`ItemTouchHelper`) → delete with Undo (re-inserts the same row). Edit and Delete are also accessibility actions. Toolbar: Change month, Delete month (confirm, `deleteFolder`, post message, pop).
- **`DayViewFragment`**: full date (`DateLabels.fullDate`), selectable Title and text. Edit → `editEntryAction(entry.getGroup())` with `entryId`; Delete → confirm, delete, post "Entry deleted", pop.
- **`DayEditFragment`**: date button (`MaterialDatePicker`, UTC millis via `DateLabels`), Title and text. New entries wait for the folder row to pick the default date (`DateLabels.defaultEntryDate`) and focus the Title; existing entries fill the form once on first load. Date, "loaded" flag and initial values are kept in instance state. An `OnBackPressedCallback` is enabled while the form differs from its starting values ("Discard changes?"). Save inserts or updates and posts "Entry added" / "Entry updated"; a new entry with empty Title and text is dropped. Delete (edit only) pops to `dayFragment`.
- **`SettingsFragment`**: Change PIN / security question → `PinFlows`; Export / Import backup → `BackupFlows`; Theme → `ThemePrefs.apply` (AppCompat recreates the activities); Colour theme → `ColourThemeSheet`; Delete all data → `PinFlows.requirePin(..., REQUEST_DELETE_ALL, ...)`, then a confirmation with month and entry counts and an "Export first" neutral button; About shows `BuildConfig.VERSION_NAME`. The Delete-all title is set in code (red), which is why it has no `android:title` in [settings.xml](../app/src/main/res/xml/settings.xml).

## Lock screen and first-run setup

Details (storage, lockout tables, reboot handling, reset tokens, accessibility) are in [SECURITY.md sections 2-4 and 6](SECURITY.md#2-credential-storage). Summary:

```mermaid
flowchart TD
    Launcher["Launcher icon"] --> Lock["LockScreenActivity"]
    Lock -- "PinManager.isPinSet() == false" --> Setup["PinSetupActivity<br/>welcome → choose PIN → confirm →<br/>practice (optional) → security question → done"]
    Setup -- "setInitialCredentials, AppLock.markUnlocked<br/>(NEW_TASK | CLEAR_TASK)" --> Main["MainActivity"]
    Lock -- "digits + tap middle strip<br/>verifyPin on SecurityExecutor" --> Check{"Result"}
    Check -- "OK" --> Unlocked["onUnlocked(): AppLock.markUnlocked"]
    Check -- "WRONG" --> Toast["toast 'Incorrect PIN'<br/>(+ forgot hint from 2nd failure)"]
    Check -- "lockout (WRONG with wait, LOCKED_OUT)" --> Close["toast 'Try again in …' + forgot hint, finishAffinity()"]
    Lock -- "hold strip 2 s, no digits" --> Recover["SecurityQuestionSheet (RECOVER)<br/>answer → new PIN twice → resetPin"]
    Recover -- "REQUEST_RECOVERED" --> Unlocked
    Unlocked -- "launch mode<br/>(NEW_TASK | CLEAR_TASK)" --> Main
    Unlocked -- "relock mode" --> Finish["finish(): back to the screen underneath"]
    Main -- "onStart while AppLock.isLocked()" --> Relock["LockScreenActivity (EXTRA_RELOCK)"]
```

- **`AppLock`** keeps a static `sLocked` flag: `true` in a new process, cleared by `markUnlocked()`, set again when `ProcessLifecycleOwner` reports the app stopped (about 700 ms after the last activity stops, so rotation does not lock). Nothing is persisted.
- **Relock mode** is used when `EXTRA_RELOCK` is set (`LockScreenActivity.newRelockIntent`, from `MainActivity.onStart`) or when the lock screen is not the task root (launcher tapped while the diary task is alive). In relock mode Back calls `moveTaskToBack(true)` instead of uncovering the diary.
- **`AppLock.launchExternal(runnable)`** sets a one-shot skip so returning from a system file picker does not ask for the PIN; it is ignored if the user was away longer than `SKIP_LOCK_MAX_AWAY_MS` (2 minutes). `AppLock.isLocked()` applies that limit itself, because on API 29+ the process "foreground" event can arrive after `MainActivity.onStart()` has already asked whether to lock. Every picker callback calls `cancelSkipNextLock()` first. Use the same pattern for any new trip to another app.
- **`PinPadView`** has three modes: `MODE_STEALTH` (lock screen, draws nothing; zones in `STEALTH_ZONES`), `MODE_PRACTICE` (outlined zones on black: setup practice and the welcome/done diagrams) and `MODE_VISIBLE` (normal keypad in sheets and setup). Holding the check key for `HOLD_TO_RECOVER_MS` (2000 ms) calls `Listener.onCheckHeld()`.
- **`PinManager`** (`PinManager.get(context)`) is the only class that reads or writes `security_prefs`. Hashing methods are `@WorkerThread`; screens run them through `SecureTaskViewModel` on `SecurityExecutor`.
- **Secrets** are `char[]` in ViewModels (`PinBuffer`), wiped after use, never in a `Bundle`, `Intent` or log. After process death security screens restart at their first step.
- **`PinFlows.requirePin`** is how other features ask for the PIN (Settings' delete-all uses it). Wrong PINs there count towards the same lockout.

## Backup export and import

Format, key derivation, limits and error reasons are specified in [SECURITY.md section 5](SECURITY.md#5-encrypted-backup-format-ddbackup-version-1). The payload is the CSV produced by `DiaryBackup` (header `"day","month","year","id","group","desc","text"`, every field quoted), gzip-compressed by `BackupFiles` and sealed by `BackupCrypto`.

```mermaid
sequenceDiagram
    participant S as SettingsFragment
    participant C as BackupController
    participant VM as BackupViewModel
    participant Sec as SecurityExecutor
    participant R as DiaryRepository executor
    S->>C: BackupFlows.startExport
    C->>C: BackupPasswordSheet (EXPORT)
    C->>C: AppLock.launchExternal(CreateDocument)
    C->>VM: runExport(uri)
    VM->>R: exportEntries(sink)
    R->>R: getAllEntriesNow, BackupFiles.createEncrypted,<br/>write, read back, verify (delete on failure)
    R-->>VM: row count → toast "Backup saved (N items)"
    S->>C: BackupFlows.startImport
    C->>C: AppLock.launchExternal(OpenDocument "*/*")
    C->>VM: readImportFile(uri)
    VM->>Sec: readAll (64 MiB cap), isEncrypted?
    alt encrypted .ddbackup
        VM-->>C: AWAITING_PASSWORD → BackupPasswordSheet (IMPORT)
        C->>VM: submitImportPassword
        VM->>Sec: BackupFiles.readEncrypted (WRONG_PASSWORD keeps the sheet open)
    else plain v2 CSV or v1 ==>> file
        VM-->>C: AWAITING_CONFIRM → BackupConfirmDialog
        C->>VM: confirmPlainImport
    end
    VM->>R: importEntries (insertAllIgnoringConflicts)
    R-->>VM: ImportResult → toast "Imported: N added, M already present"
```

- `BackupViewModel` is Activity-scoped and exposes a `State` (`IDLE`, `AWAITING_EXPORT_LOCATION`, `EXPORTING`, `READING`, `AWAITING_PASSWORD`, `DECRYPTING`, `WRONG_PASSWORD`, `AWAITING_CONFIRM`, `IMPORTING`) plus one-shot `Message`s. `BackupController` shows whichever sheet or dialog the state needs, so the flow survives rotation; the sheets and dialogs dismiss themselves when the state moves on.
- If the process dies while the "save" picker is open, the export password is gone: the export is abandoned with "The backup was interrupted" and the created document is deleted.
- Import never overwrites: rows whose `id` already exists are skipped.
- No storage permission is needed; the pickers grant access to one document. `BackupController.suggestedFileName` gives `DigitalDiary-yyyy-MM-dd.ddbackup`.

## Dictation

`DictationController` (`@RequiresApi(33)`) wraps `SpeechRecognizer.createOnDeviceSpeechRecognizer` in a segmented session: `EXTRA_SEGMENTED_SESSION` is set to `EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS` (5 min), passed as an `int` because Google's on-device service reads it with `getInt()` (a `long` reads as 0 and the service silently drops the segmented session). The complete-silence variant is not used because that service caps it at 10 s. The controller reports `onListening` / `onPartial` / `onFinalSegment` / `onStopped(StopReason, errorCode)`, stops itself after 5 minutes without speech, treats `onResults` as a final segment for recognisers without segmented sessions, and gives up 3 s after a stop if the recogniser never reports the end. `isAvailable(Context)` (API 33+ and `isOnDeviceRecognitionAvailable`) decides whether `DayEditFragment` shows the mic button.

`DictationText` (pure Java, unit-tested) computes where a phrase goes and the spacing and capitalisation around it: a selection is replaced; a space is added before the phrase unless it follows whitespace, and after it when the cursor was before a letter or digit; the first letter is capitalised at the start of the field, after a sentence end or after a new line.

`DayEditFragment` owns the `RECORD_AUDIO` request: a rationale dialog, then `RequestPermission` under `AppLock.launchExternal` (so the system dialog does not trigger the re-lock), a Snackbar on denial, and an "Open settings" dialog when permanently denied. A missing language pack is reported from the recogniser's error with a **Download** action (`triggerModelDownload`). Phrases go into the field that last had focus (Title or text) with `Editable.replace`, so they are ordinary, unsaved text. Dictation is cancelled in `onPause` (the phrase in progress is dropped) and the recogniser released in `onDestroyView`. Privacy: on-device recogniser only, no cloud fallback, no audio stored, recognised text never logged. Design and deviations from the plan: [plans/speech-to-text.md](plans/speech-to-text.md).

## Theming

Files: [values/themes.xml](../app/src/main/res/values/themes.xml), [values-v23/themes.xml](../app/src/main/res/values-v23/themes.xml), [values-v27/themes.xml](../app/src/main/res/values-v27/themes.xml), [values/colors.xml](../app/src/main/res/values/colors.xml), [values-night/colors.xml](../app/src/main/res/values-night/colors.xml), `values/bools.xml` / `values-night/bools.xml`.

```
Theme.Material3.DayNight.NoActionBar
  Base.Theme.DigitalDiary        colour roles, dialog and bottom-sheet overlays (values/themes.xml)
    Platform.Theme.DigitalDiary  system bars: black on API 21-22 (values),
                                 surface-coloured status bar on 23+ (values-v23),
                                 surface-coloured navigation bar too on 27+ (values-v27)
      Theme.DigitalDiary         used by the application, MainActivity and PinSetupActivity

Theme.Material3.Dark.NoActionBar
  Theme.DigitalDiary.Stealth     LockScreenActivity: pure black, no toolbar, in light and dark mode
```

- **One theme, two palettes.** `Base.Theme.DigitalDiary` points every Material 3 colour role at `@color/md_theme_*`. `values/colors.xml` holds the light values and `values-night/colors.xml` the dark ones with the same names. Brand: indigo primary (`#3A3D5C` light), brick secondary (`#9E2A2B` light), warm surfaces. `@bool/light_system_bars` (true by day, false at night) picks dark or light system-bar icons on API 23+/27+.
- **Night mode** comes from `ThemePrefs`: the Theme `ListPreference` stores `system`, `light` or `dark` under key `theme` in the default `SharedPreferences`; `DiaryApplication` applies it at start-up and `SettingsFragment` when it changes. "System default" is `MODE_NIGHT_FOLLOW_SYSTEM` on API 29+ and `MODE_NIGHT_AUTO_BATTERY` below.
- **Widget styles** in `values/themes.xml`: `Widget.DigitalDiary.ExtendedFab` (secondary-coloured FABs), `.Button.Tonal`, `.ListCard`, `.MonthButton` (with the `res/color/month_button_*` state lists), `.EditorField`, `.DestructiveDialogButton`.
- **Overlays:** `ThemeOverlay.DigitalDiary.MaterialAlertDialog` (and `.Destructive`, red positive button, used by `Dialogs.destructive`), `ThemeOverlay.DigitalDiary.BottomSheetDialog` (edge-to-edge, `adjustResize`). `SecureBottomSheet.useDarkTheme()` switches a security sheet to Material 3's dark bottom-sheet theme (the RECOVER sheet over the black lock screen).
- **Colour themes.** A second appearance setting, Settings → Colour theme, chooses one of the `ColourTheme` values: Indigo (default), Wallpaper (API 31+ only), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine or Dracula. `ColourThemeSheet` stores the value under key `colour_theme` in the default `SharedPreferences` through `ThemePrefs.saveColourTheme`, then recreates the Activity. Each themed Activity (`MainActivity`, `PinSetupActivity`) calls `ThemePrefs.applyColourTheme(this)` first in `onCreate`, before `super.onCreate`, so restored dialogs and sheets get it too. That applies the theme's `ThemeOverlay.DigitalDiary.Palette.*` style with `Theme.applyStyle(overlay, true)`, or `DynamicColors.applyToActivityIfAvailable` for Wallpaper; Indigo applies nothing. The overlays live in `values/themes_palettes.xml` (light) and `values-night/themes_palettes.xml` (dark) under the same names, so they combine with the separate night mode. They replace only colour roles. An unknown value, or Wallpaper below Android 12, falls back to Indigo. `LockScreenActivity` never applies a colour theme. The previews read each palette from `ThemePrefs.previewContext`, a `ContextThemeWrapper` of `Theme.DigitalDiary` plus the overlay.
- Code and layouts use theme attributes (`?attr/colorPrimary`, `MaterialColors.getColor(...)`) rather than `@color/md_theme_*` directly.
- `targetSdk` is 34, so the app does not have to handle API 35's forced edge-to-edge layout (bottom sheets opt in to edge-to-edge themselves).

## Resource naming conventions

| Kind | Pattern | Examples |
|---|---|---|
| Layouts | `activity_*`, `fragment_*` (screens), `item_*` (list rows, repeated buttons), `sheet_*` (bottom sheets), `dialog_*`, `view_*` (reusable views) | `fragment_day_edit`, `item_month`, `sheet_month_picker`, `dialog_backup_progress`, `view_pin_pad_entry` |
| View IDs (UI screens) | `<widget>_<what>`: `list_`, `text_`, `edit_`, `button_`, `fab_`, `grid_`, `empty_` | `list_months`, `text_entry_title`, `edit_year`, `fab_new_entry`, `empty_entries` |
| View IDs (security layouts) | short per-layout prefix | `bp_*` (backup password sheet), `sq_*` (security question sheet), `pin_entry_*`, `pin_sheet_*`, `setup_*`, `question_*`, `practice_*` |
| Menus | `menu_<screen>`, `menu_<thing>_row` for popups | `menu_day_view`, `menu_month_row` |
| Menu item IDs | `action_*` | `action_save_entry`, `action_delete_month` |
| Navigation | camelCase: destinations `<screen>Fragment` / `<name>Sheet`, actions `<verb><Thing>Action`, args `folderId` / `entryId` | `dayEditFragment`, `openMonthAction` |
| Drawables | `ic_*` (Material icons, vector), `bg_*` (backgrounds) | `ic_delete_forever`, `bg_month_badge` |
| Colours | `md_theme_*` Material 3 roles; `res/color/<widget>_*` state lists | `md_theme_surface_container`, `month_button_stroke` |
| Animations | `nav_enter` / `nav_exit` / `nav_pop_enter` / `nav_pop_exit` (navigation), `fade_in` / `fade_out` (lock screen and setup) | |
| Strings | `strings.xml`: `action_*`, `title_*`, `hint_*`, `empty_*`, `pref_*`, `pref_key_*` (untranslatable preference keys), plurals for counts. `strings_security.xml`: `security_*` and `backup_*` | `pref_key_theme`, `security_incorrect_pin`, `backup_error_damaged` |
| Dimensions | describe the use | `screen_padding`, `list_spacing`, `list_bottom_padding_for_fab` |

## Threading

| Where | What runs there |
|---|---|
| Main thread | All UI, `LiveData` observers, sorting a month's entries (`EntryDateComparator`), `ResultCallback` / `SecurityExecutor.Callback` results. |
| `DiaryRepository` single-thread executor | Every write (`insert`, `update`, `delete`, `deleteFolder`, `deleteAll`) in submission order, fire-and-forget. Backup export (one-shot read, encryption, writing, read-back verification) and the import's transactional insert. Exceptions from plain writes are not caught; export/import report them through `onError`. |
| Room's query executor | `LiveData` queries; results are re-delivered whenever `diary_table` changes, which is how lists refresh after a write. |
| `SecurityExecutor` (thread `DigitalDiary-security`) | PIN and answer hashing (`PinManager`, through `SecureTaskViewModel`), reading the import file, decrypting it. One thread, so checks are serialised and the lockout counters stay consistent. |

Fragments observe with `getViewLifecycleOwner()` (except `SettingsFragment`, which observes the counts with the fragment itself), so observers go away with the view.

Because export encryption runs on the repository executor, writes submitted during an export (for example an entry saved right after tapping Export) wait until the export finishes.

## Tests

Run `./gradlew testDebugUnitTest` (JVM) and `./gradlew connectedDebugAndroidTest` (device or emulator). Counts are from `app/build/test-results/testDebugUnitTest` for version 4.0: **141 JVM tests in 13 classes, all passing.**

| Test | Type | Tests | Covers |
|---|---|---|---|
| `AppLockTest` | JVM | 10 | Starts locked, re-locks after background, `skipNextLock` / `launchExternal` within and beyond `SKIP_LOCK_MAX_AWAY_MS`, cancel. Uses the package-private `onAppBackgrounded(nanos)` / `onAppForegrounded(nanos)` hooks. |
| `BackupCryptoTest` | JVM | 17 | `.ddbackup` v1: golden vector, round trips, header layout, NFC passwords, wrong password, tampering, truncation, unknown versions/algorithms, iteration limits, fresh salt and nonce, key wiping. |
| `BackupFilesTest` | JVM | 12 | Encrypted round trips, wrong password, authenticated-but-not-CSV, plain v2 CSV (with and without BOM) and v1 files, invalid UTF-8, file-size cap, gzip bomb. |
| `ColourThemeTest` | JVM | 5 | Stored value → palette, unknown values and Wallpaper below API 31 fall back to Indigo. |
| `CredentialHasherTest` | JVM | 14 | PBKDF2 vectors, record format, answer normalisation. |
| `DateLabelsTest` | JVM | 5 | Month and day labels with a fixed locale, localised month names, UTC round trip, default entry date. |
| `DiaryBackupTest` | JVM | 18 | CSV round trip of tricky text, header, nulls, CRLF/BOM, legacy `==>>`, rejection of bad files. |
| `DictationTextTest` | JVM | 18 | Insertion at the cursor: empty field, mid-word, after punctuation or a new line (capitals), whitespace (no double space), replacing a selection. |
| `EntryDateComparatorTest` | JVM | 5 | Ordering by year, month, day. |
| `PinBufferTest` | JVM | 2 | Append/backspace/take, and that typing more than 12 digits never matches. |
| `PinManagerTest` | JVM | 27 | Setup, checks, wrong-PIN count, persisted lockouts (new instance, reboot), commit-before-hash, reset tokens, malformed records. |
| `PinRulesTest` | JVM | 5 | Length, digits, repeats, runs. |
| `ThemePrefsTest` | JVM | 3 | `nightModeFor`: explicit Light/Dark, System default by API level, unknown values. |
| `DayFragmentTest` | Instrumented | 1 | Launches `DayFragment` in a `FragmentScenario` with a `TestNavHostController` and checks the "New entry" FAB navigates to `dayEditFragment`. |
| `SecurityCryptoDeviceTest` | Instrumented | 3 | RFC 6070 PBKDF2 vectors and the golden backup on the Android crypto provider; logs timings under the tag `SecurityCryptoTiming`. |

Test helpers: `FakeClock` (manually advanced `Clock`) and `InMemoryKeyValueStore` (can simulate failed commits).

The security, backup and date logic is plain Java behind small interfaces (`KeyValueStore`, `Clock`) precisely so that it can be tested on the JVM; keep Android types out of those classes. The JVM tests use plain JUnit 4.13.2 (no Robolectric), so anything that touches `android.*` at run time needs an instrumented test.

Not covered by automated tests: the DAO queries (a Room in-memory database test for `deleteFolder`, `getFolderSummaries` and `insertAllIgnoringConflicts` would be the next good addition), the lock and setup activities, and the backup UI flow.

## How to make common changes

### Add a field to entries

1. **Entity.** Add a private field with `@ColumnInfo(name = "...")`, a getter and setter, and a default in the `DiaryEntry` constructor.
2. **Migration.** Bump `version` to 2 in `DiaryRoomDatabase`, write `MIGRATION_1_2` (`ALTER TABLE diary_table ADD COLUMN ... NOT NULL DEFAULT ...`) and register it in `DiaryRepository`. See [Database version and migrations](#database-version-and-migrations).
3. **Editor.** Add the view to `fragment_day_edit.xml`; in `DayEditFragment` fill it in `fillForm`, write it in `copyFormInto`, include it in `hasUnsavedChanges`, and save any non-text value in `onSaveInstanceState`.
4. **Display.** `fragment_day_view.xml` / `DayViewFragment.showEntry`; if it shows in the list, `item_entry.xml` / `DayFragment.EntryViewHolder.bind` and the `areContentsTheSame` check of `EntryListAdapter`.
5. **Backup payload.** Append the column to `DiaryBackup.HEADER`, `toRow` and `parseRow`. `readCsv` currently requires the header to equal `HEADER` exactly and `parseRow` requires `HEADER.length` fields, so make it also accept the old 7-column header (filling the default) or every existing backup stops importing. Keep the legacy `==>>` reader at 7 fields. Do not change the `.ddbackup` container for this ([SECURITY.md, "Adding format version 2"](SECURITY.md#adding-format-version-2), step 5).
6. **Older apps.** A v3.0 app that opens a backup with the new header reports it as damaged (`BackupFiles.parseOpened` maps any CSV error to `DAMAGED`). If that matters, detect an unknown newer header and report `UNSUPPORTED_VERSION` instead.
7. **Tests.** Add cases to `DiaryBackupTest` (new header, old header) and `BackupFilesTest`, and test the migration on a device with existing data.

### Add a screen or a sheet

1. Create the class and its layout (`fragment_*` for a screen, `sheet_*` for a bottom sheet). A plain bottom sheet extends `BottomSheetDialogFragment` and calls `SecureWindows.apply(getDialog())` in `onStart` (as `MonthPickerSheet` does); a sheet that handles secrets extends `SecureBottomSheet`. Dialog windows do not inherit `FLAG_SECURE` from the Activity, so never skip this.
2. Add a `<fragment>` (screen) or `<dialog>` (sheet) destination to `nav_graph.xml`, with `<argument>`s and an `<action>` from each source. Copy the `nav_*` animations for screens; leave them off for sheets. A sheet that navigates on to a screen should `popUpTo` itself inclusive, like `monthPickerSheet`'s `openMonthAction`.
3. Give it an `android:label` (toolbar title) or set the title in code with `NavHelper.setTitle`.
4. Build once so Safe Args generates the `*Args` / `*Directions` classes.
5. Navigate with `NavHelper.navigate(this, SourceDirections.yourAction(...))`; return with `popBackStack()`, leaving a message with `NavHelper.postMessage` if the previous screen should show a Snackbar.
6. Get data from `new ViewModelProvider(this).get(AppViewModel.class)` and observe with `getViewLifecycleOwner()`. Add toolbar items with a `MenuProvider` on the view lifecycle, and confirmation dialogs with `Dialogs`.
7. Strings go in `strings.xml` (`strings_security.xml` only for security/backup text).

Something that is not part of the navigation (a flow callable from several places) can follow the `PinFlows` / `BackupFlows` pattern instead: a small static entry point that shows a `DialogFragment` on the Activity's fragment manager and returns results through the Fragment Result API or an Activity-scoped ViewModel.

### Change colours

- Edit the `md_theme_*` values in **both** `values/colors.xml` (light) and `values-night/colors.xml` (dark); keep the names identical. These are the Indigo palette.
- Other palettes are overlays in `values/themes_palettes.xml` and `values-night/themes_palettes.xml`. To add one, add the overlay in both files, a `ColourTheme` value and a label in `strings_themes.xml`. Keep text at WCAG AA contrast (4.5:1) on every surface level.
- Never reference `@color/md_theme_*` from layouts, styles or code: use theme attributes, or the overlays won't recolour it.
- If a surface changes between light and dark, check `@bool/light_system_bars` and the `Platform.Theme.DigitalDiary` overrides in `values-v23` / `values-v27`.
- Keep `Theme.DigitalDiary.Stealth` pure black: the lock screen must not flash a colour.
- Per-widget looks (FABs, cards, month buttons, destructive dialog button) are the `Widget.DigitalDiary.*` styles in `values/themes.xml`.

### Add a setting

1. Add a string key to `strings.xml` as `pref_key_<name>` with `translatable="false"`, plus title and summary strings.
2. Add the `Preference` (or `ListPreference`, `SwitchPreferenceCompat`, ...) to the right `PreferenceCategory` in [settings.xml](../app/src/main/res/xml/settings.xml), with an `ic_*` icon. Use `android:persistent="false"` for actions.
3. Stored values go in the default `SharedPreferences`. Follow `ThemePrefs`: a small class with the key, the allowed values and a pure function for the logic, unit-tested on the JVM. Apply it at start-up from `DiaryApplication` if needed.
4. Actions: wire them in `SettingsFragment.onCreatePreferences` with `onClick(R.string.pref_key_..., ...)`. For anything destructive or sensitive, call `PinFlows.requirePin` first and continue in a fragment result listener, as Delete all data does.
5. A new `ListPreference` gets the secure Material dialog automatically (`onDisplayPreferenceDialog`). Other preference dialog types (for example `EditTextPreference`) would use androidx.preference's default dialog, which is not marked secure; give them their own `DialogFragment` that calls `SecureWindows.apply`.
6. Android backup is disabled, so settings are not restored on a new phone; they are also not part of the diary backup.

### Bump dependencies or minSdk

- Library versions are in [app/build.gradle](../app/build.gradle); plugin versions (AGP, Safe Args) in the root [build.gradle](../build.gradle); repositories in [settings.gradle](../settings.gradle); the Gradle version in `gradle/wrapper/gradle-wrapper.properties`.
- Keep `nav_version` in `app/build.gradle` equal to the `androidx.navigation.safeargs` plugin version.
- The pinned AndroidX versions are the newest that support `minSdk 21`: appcompat 1.8, Room 2.8, fragment 1.9, Navigation 2.10 and lifecycle 2.10 need `minSdk` 23. Raise `minSdk` first, then upgrade. With `minSdk` 23 the API 21-22 branch of `Platform.Theme.DigitalDiary` in `values/themes.xml` can take the `values-v23` content.
- Keep `fragment-testing-manifest` as `debugImplementation` and `fragment-testing` as `androidTestImplementation` (putting all of `fragment-testing` in the debug APK breaks Espresso; see the comment in `app/build.gradle`).
- The PBKDF2-HMAC-SHA1 and hex choices in `CredentialHasher` and `BackupCrypto` exist because of API 21. Raising `minSdk` does not by itself allow changing them: stored PIN records and v1 backups must keep working. Follow [SECURITY.md](SECURITY.md) (record upgrades through `MATCH_NEEDS_REHASH`; a new backup format version).
- Raising `targetSdk` to 35+ turns on forced edge-to-edge; the Activities would then need window-inset handling, and `Window.setStatusBarColor` / `setNavigationBarColor` (used by `LockScreenActivity`) no longer apply.
- opencsv 5.x would remove the commons-text and commons-beanutils advisories. `DiaryBackup` uses `CSVWriter`, `CSVReaderBuilder`, `CSVReader` and `RFC4180Parser`; after upgrading, check `DiaryBackupTest` and `BackupFilesTest` (5.x changed some exception types) and that the `commons-logging` exclusion still applies.
- Verify with `./gradlew clean assembleDebug testDebugUnitTest assembleDebugAndroidTest lintDebug`, then `connectedDebugAndroidTest` on a device.

### Add a backup format version

- **Container change** (new KDF, cipher, header layout): follow [SECURITY.md, "Adding format version 2"](SECURITY.md#adding-format-version-2). v1 files must keep opening and the v1 golden vector in `BackupCryptoTest` / `SecurityCryptoDeviceTest` must stay unchanged.
- **Payload change** (new columns): version it in `DiaryBackup` by accepting both the old and the new header row, as in [Add a field to entries](#add-a-field-to-entries). The container stays v1.
- Map any new failure to a `BackupException.Reason` and give it a message in `BackupViewModel.messageFor` / `strings_security.xml`.

### Open another app's screen without re-locking

Leaving the app locks it. For a deliberate trip (a system picker, a share sheet), start it with `AppLock.launchExternal(() -> launcher.launch(...))` and call `AppLock.cancelSkipNextLock()` first thing in the result callback, as `BackupController` does.

## Known quirks

Found while reading the code; none of them breaks the app.

- **Duplicate queries.** `DiaryEntryDAO.getAllFolders` and `getEntriesInFolder` run the same SQL with different arguments.
- **Unused code.** `AppViewModel.getAllEntries`, `loadEntry` and `getEntryLiveData` (and `DiaryRepository.getAllEntries` / `DiaryEntryDAO.getAllEntries`) have no caller.
- **Entries do not follow their month.** Changing a month's month or year updates only the folder row; the editor accepts dates outside the month and the card then shows the full date.
- **The export toast counts months as items.** "Backup saved (N items)" counts month folders too. (The unencrypted-backup confirmation counts entries only.)
- **Plain alert dialogs** (`Dialogs`) close on rotation instead of being restored.
- **Plain writes have no error path.** If an `insert` / `update` / `delete` on the repository executor throws, the exception is not caught.
- **Database not encrypted, small PIN keyspace, toasts and the file picker not covered by `FLAG_SECURE`**: see [SECURITY.md section 1](SECURITY.md#1-threat-model).
