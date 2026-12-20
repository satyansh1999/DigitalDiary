# Digital Diary architecture and developer guide

This guide describes how the app is built so that it can be changed safely. It describes version 5.1 of the app. Build instructions are in [BUILDING.md](BUILDING.md); the PIN, lockout, screen protection and backup encryption are specified in [SECURITY.md](SECURITY.md), which this guide links to rather than repeats.

All Java sources are in one package, `io.github.satyanshs.digitaldiary`, under [app/src/main/java/io/github/satyanshs/digitaldiary/](../app/src/main/java/io/github/satyanshs/digitaldiary/). Class names below refer to files in that folder.

Words: the database and the code say **folder** (a month row) and **entry** (a day entry). The UI says **month** and **entry**.

## Contents

- [Project structure](#project-structure)
- [Layers](#layers)
- [Data model](#data-model)
- [Database version and migrations](#database-version-and-migrations)
- [DAO, repository and ViewModel methods](#dao-repository-and-viewmodel-methods)
- [Screens and navigation](#screens-and-navigation)
- [Lock screen and first-run setup](#lock-screen-and-first-run-setup)
- [Backup export and import](#backup-export-and-import)
- [Writing: editor, drafts and entry view](#writing-editor-drafts-and-entry-view)
- [Discover: search, calendar, On this day and statistics](#discover-search-calendar-on-this-day-and-statistics)
- [Protection hooks: launcher aliases, Lock now, privacy cover, backup reminder](#protection-hooks-launcher-aliases-lock-now-privacy-cover-backup-reminder)
- [Daily writing reminder](#daily-writing-reminder)
- [Dictation](#dictation)
- [Theming](#theming)
- [Resource naming conventions](#resource-naming-conventions)
- [Threading](#threading)
- [Tests](#tests)
- [How to make common changes](#how-to-make-common-changes)
- [Known quirks](#known-quirks)

## Project structure

```
DigitalDiary/
├── build.gradle                Plugin versions (AGP, Navigation Safe Args)
├── settings.gradle             Repositories, includes :app
├── gradle.properties           JVM args, android.useAndroidX
├── gradle/wrapper/             Gradle wrapper (8.14.9)
├── README.md                   Overview and links to the documents below
├── CHANGELOG.md                What changed in each version
├── docs/
│   ├── ARCHITECTURE.md         Developer guide (this file)
│   ├── BUILDING.md             Requirements, build, install, tests, lint
│   ├── FEATURES.md             Everything the app does, by area
│   ├── LIMITATIONS.md          Known issues and limitations
│   ├── MIGRATING.md            Moving a diary from the old app (v1/v2)
│   └── SECURITY.md             Threat model, PIN storage, lockout, .ddbackup format, protect features
└── app/
    ├── build.gradle            SDK levels, version, dependencies, R8 for release, SECURE_WINDOWS / -PallowScreenshots
    ├── proguard-rules.pro      R8 keep rules; strips Log.v/d/i from release builds
    ├── schemas/                Room schema JSON for each database version (1, 2)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml     3 activities, 4 launcher aliases, 2 receivers, permissions, Android backup off
        │   ├── java/io/github/satyanshs/digitaldiary/
        │   │   ├── DiaryApplication, MainActivity          App start-up; single host Activity
        │   │   ├── MonthFragment, MonthPickerSheet         Home (months, On this day) and the month bottom sheet
        │   │   ├── DayFragment, DayViewFragment,           Entries of a month, entry view, editor
        │   │   │   DayEditFragment, MoodPicker
        │   │   ├── DraftPolicy, WordCount, HashtagParser   Writing logic (drafts, word count, #tags)
        │   │   ├── SearchFragment, CalendarFragment,       Search, calendar and statistics screens
        │   │   │   StatsFragment, CalendarDaySheet, ...
        │   │   ├── SearchSnippet, CalendarGrid,            Discover logic
        │   │   │   StreakCalculator, DiaryStats
        │   │   ├── SettingsFragment, ThemePrefs,           Settings screen and its stored values
        │   │   │   PrivacyPrefs, LauncherAliases
        │   │   ├── WritingReminder, WritingReminder-     Daily writing reminder (alarm, notification)
        │   │   │   Receiver, WritingReminderRescheduler
        │   │   ├── ColourTheme, ColourThemeSheet, ...      Colour palettes and their picker
        │   │   ├── DictationController, DictationText      On-device dictation in the editor
        │   │   ├── NavHelper, Dialogs, DateLabels,         UI helpers
        │   │   │   ConfirmDialogFragment, ...
        │   │   ├── AppViewModel, DiaryRepository,          Data layer (Room)
        │   │   │   DiaryRoomDatabase, Migrations,
        │   │   │   DiaryEntryDAO, DiaryEntry, EntryDraft,
        │   │   │   EntryPreview, EntryStat, ...
        │   │   ├── AppLock, LockScreenActivity,            Lock screen, first-run setup, PIN logic
        │   │   │   PinSetupActivity, PinManager, ...
        │   │   ├── PinFlows, PinSheet,                     PIN and security-question sheets
        │   │   │   SecurityQuestionSheet, ...
        │   │   ├── BackupFlows, BackupController,          Encrypted export/import
        │   │   │   BackupViewModel, BackupCrypto,
        │   │   │   BackupFiles, DiaryBackup,
        │   │   │   ImportPlanner, ...
        │   │   └── SecureWindows, SecureBottomSheet, ...   FLAG_SECURE helpers
        │   └── res/                    Layouts, menus, nav graph, themes (values, values-night,
        │                               values-v23, values-v27, values-v31), strings per area
        │                               (strings_writing, strings_discover, strings_protect, ...),
        │                               settings.xml, launcher icons for the disguises
        ├── test/                       JVM unit tests (278 tests in 25 classes, plus FakeClock and InMemoryKeyValueStore)
        └── androidTest/                Instrumented tests (46 tests in 10 classes: DAO, repository, migration,
                                        screens, dialogs, launcher aliases, crypto)
```

Every class is listed with its role under [Layers](#layers).

## Layers

```mermaid
flowchart TD
    subgraph Activities
        Alias["LauncherDefault / Notes / Calculator / Weather<br/>(activity-aliases)"]
        Lock["LockScreenActivity<br/>(stealth PIN pad, not exported)"]
        Setup["PinSetupActivity<br/>(first run)"]
        Main["MainActivity<br/>(toolbar + NavHostFragment,<br/>BackupHost, Lock now, privacy cover)"]
    end
    subgraph Screens["Fragments and sheets (nav_graph.xml)"]
        UI["MonthFragment, MonthPickerSheet, DayFragment,<br/>DayViewFragment, DayEditFragment, SettingsFragment"]
        Discover["SearchFragment, CalendarFragment, StatsFragment,<br/>CalendarDaySheet, SearchViewModel, CalendarViewModel"]
        Logic["DraftPolicy, WordCount, HashtagParser,<br/>SearchSnippet, CalendarGrid, StreakCalculator, DiaryStats"]
        Helpers["NavHelper, Dialogs, ConfirmDialogFragment,<br/>DateLabels, ThemePrefs, PrivacyPrefs, LauncherAliases"]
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
        Repo["DiaryRepository<br/>(singleton, write executor,<br/>ImportPlanner)"]
        DB["DiaryRoomDatabase v2<br/>digital_diary.db, Migrations"]
        DAO["DiaryEntryDAO"]
        Entity["DiaryEntry, EntryDraft,<br/>FolderSummary, EntryPreview, EntryStat"]
    end
    App["DiaryApplication.onCreate()"]
    SecExec["SecurityExecutor<br/>(background thread)"]

    App --> Repo
    App --> AppLock
    App --> Helpers
    Alias --> Lock
    Lock --> PinManager
    Lock --> Setup
    Lock --> Main
    Setup --> PinManager
    Main -- "onStart: locked?" --> AppLock
    Main --> UI
    Main --> Discover
    UI --> VM
    UI --> Logic
    UI --> Helpers
    Discover --> Logic
    Discover --> Repo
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
| Start-up | `DiaryApplication` | `Application` subclass (manifest `android:name`). `onCreate` calls `DiaryRepository.init`, `AppLock.init` and `ThemePrefs.applySaved`, and re-arms the daily writing reminder if it is on (a force stop drops alarms). |
| Activities | `LockScreenActivity` | Stealth PIN pad, started through the launcher aliases (not exported itself); first run hands over to `PinSetupActivity`. See [Lock screen](#lock-screen-and-first-run-setup). |
| | `PinSetupActivity` | First-run setup (welcome, choose and confirm PIN, practice, security question, done). Not exported. |
| | `MainActivity` | Hosts the toolbar and the `NavHostFragment`; re-shows the lock screen in `onStart` when locked; implements `BackupHost`; owns Lock now, the privacy cover and the backup reminder. Not exported. |
| Screens | `MonthFragment` | Home: On this day card and the list of months with entry counts; month delete with Undo. |
| | `MonthPickerSheet` | Bottom sheet: create a month or change one's month/year. |
| | `DayFragment` | Entries of one month (previews); draft card; swipe/long-press delete with Undo; month delete with Undo. |
| | `DayViewFragment` | Read-only entry: meta line (mood, words, reading time), `#tag` chips, favourite toggle. |
| | `DayEditFragment` | Entry editor: date, mood, star, Title, text, word count, prompts, dictation, draft autosave. Nested `EditorState` ViewModel. |
| | `MoodPicker` | Custom view: five mood faces as a single-choice group that can be cleared; `labelFor(mood)` gives the name. |
| | `SearchFragment`, `SearchViewModel` | Search screen; query and filters in the ViewModel's `SavedStateHandle`. |
| | `CalendarFragment`, `CalendarViewModel` | Month grid with entry days; shown month in saved state. |
| | `CalendarDaySheet` | `SecureBottomSheet` with a day's entries and "Write an entry for this day" (creates the month if missing). |
| | `MonthYearPickerDialog` | Month/year wheel dialog for the calendar title (`SecureDialogFragment`). |
| | `StatsFragment`, `MonthBarChartView` | Statistics screen and its entries-per-month bar chart (custom view, theme colours). |
| | `SettingsFragment` | `PreferenceFragmentCompat` on `res/xml/settings.xml`. |
| | `DeleteAllDialogFragment` | The final "Delete all data?" dialog (Delete / Export first / Cancel); survives rotation. |
| UI helpers | `NavHelper` | Guarded `navigate`, Snackbar messages for the previous screen, Snackbars tied to a view's lifecycle, dynamic toolbar titles. |
| | `Dialogs` | Material alert dialog builders (`builder`, `destructive`) and `show`, which marks the window secure. Used directly only for dictation's permission dialogs. |
| | `ConfirmDialogFragment` | Rotation-safe, secure yes/no dialog; result through the Fragment Result API with an optional payload `Bundle`. |
| | `DateLabels` | Locale-aware date labels (skeletons through a `PatternSource`) and `MaterialDatePicker` UTC conversions. Pure Java. |
| | `AndroidDatePatterns` | `DateLabels.PatternSource` on the device: cached `DateFormat.getBestDateTimePattern`. |
| | `ThemePrefs` | Theme setting (System default / Light / Dark) mapped to `AppCompatDelegate` night modes. |
| | `PrivacyPrefs` | Private keyboard, last backup time, backup reminder period and state, chosen launcher alias (default `SharedPreferences`); pure reminder rule. |
| | `LauncherAliases` | Enables one launcher alias and disables the others; sets the Recents task description. `Option` enum mirrors the manifest. |
| Reminder | `WritingReminder` | Daily writing reminder: settings, next trigger time (pure, `nextTriggerAt`), exact alarm with an inexact fallback, notification channel and notification. |
| | `WritingReminderReceiver` | Not exported. The alarm's receiver: arms the next day, then shows the reminder unless an entry is dated today (`countEntriesOnDay`, with `goAsync`). |
| | `WritingReminderRescheduler` | Exported for system broadcasts (boot, package replaced, time, time zone, exact-alarm permission); only calls `WritingReminder.reschedule`. |
| | `ColourTheme` | Enum of colour palettes: stored value, label, overlay style; `fromValue` falls back to Indigo. |
| | `ColourThemeSheet`, `ThemeSwatchView` | Bottom sheet that picks a colour theme; each row draws a preview of the palette. |
| | `DictationController` | `@RequiresApi(33)` wrapper around the on-device `SpeechRecognizer` in a segmented session. |
| | `DictationText` | Where a dictated phrase goes, with spacing and capitals. Pure Java. |
| | `SecureListPreferenceDialog` | Material 3, `FLAG_SECURE` replacement for the `ListPreference` dialog (Theme, App icon, Backup reminder). |
| Writing and discover logic (pure Java) | `DraftPolicy` | Whether a stored draft is worth offering. |
| | `WordCount` | Word count (letters/digits runs; CJK per character) and reading time (200 words a minute). |
| | `HashtagParser` | `#tags` in a text: word start, any script, at least one letter, at most 50 characters, unique case-insensitively. |
| | `SearchSnippet` | Snippet around the first match in a preview, and the match range to highlight. |
| | `CalendarGrid` | Month layout (blank cells, rows, column order for any first weekday) and date arithmetic (`epochDay`, `dayOfWeek`, `daysInMonth`). |
| | `StreakCalculator` | Current and longest streak of days with entries. |
| | `DiaryStats` | Totals and breakdowns from `EntryStat` rows. |
| Data | `DiaryEntry` | Room entity `diary_table`, holding both month folders and entries. |
| | `EntryDraft` | Room entity `entry_draft`: one unsaved editor draft per target. |
| | `FolderSummary` | Query result: a folder row (`@Embedded`) plus `entryCount`. Not a table. |
| | `EntryPreview`, `EntryStat` | Query results for lists/search (300-character preview) and statistics (no text). |
| | `SearchFilter`, `SearchQuery` | Immutable search filters (favourites, mood, year); `LIKE` pattern escaping. |
| | `DiaryEntryDAO` | Room DAO for both tables. |
| | `DiaryRoomDatabase` | `@Database(version = 2, exportSchema = true)`; `SECURE_DELETE` open callback. |
| | `Migrations` | `MIGRATION_1_2` and `ALL`. |
| | `DiaryTypeConverters` | `UUID` ⇄ TEXT, null-safe. |
| | `DiaryRepository` | Singleton; builds the database, runs writes, counts, drafts and backup DB work on a single-thread executor with `ResultCallback`s. |
| | `AppViewModel` | Thin pass-through to the repository; each screen gets its own instance. |
| | `EntryDateComparator` | Sorts entries by date, then `created_at`, then id; `PREVIEWS` sorts `EntryPreview`s by date, `created_at`, `rowId`. |
| App lock | `AppLock` | Process-wide locked flag driven by `ProcessLifecycleOwner`; `lockNow`; `launchExternal` for the file pickers. |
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
| | `BackupViewModel` | Activity-scoped state machine and background work of export and import; import checks; records the last backup time. |
| | `BackupPasswordSheet` | Backup password sheet (export: password + confirm; import: one field). |
| | `BackupConfirmDialog` | "Unencrypted older backup" confirmation. |
| | `BackupProgressDialog` | Non-cancellable progress dialog. |
| | `BackupFiles` | Entries ⇄ file bytes: gzip + encrypt, size caps, plain CSV/legacy reading. Pure Java. |
| | `BackupCrypto` | The `.ddbackup` v1 container (PBKDF2 + AES-256-GCM). Pure Java. |
| | `DiaryBackup` | The CSV payload (own RFC 4180 reader/writer, header v2 and v1, legacy `==>>` reader, validation, `checkImportable`). Pure Java. |
| | `ImportPlanner` | Decides which imported rows to insert and into which month folder (merge, orphans). Pure Java. |
| | `BackupException` | Failure reasons (`NOT_A_BACKUP`, `WRONG_PASSWORD`, `DAMAGED`, `ENTRY_TOO_LONG`, `INVALID_DATE`, ...). |
| Screen protection | `SecureWindows` | Sets `FLAG_SECURE` on an Activity or dialog window (unless `BuildConfig.SECURE_WINDOWS` is false). |
| | `SecureBottomSheet` | Base of the secure sheets: secure, fully expanded, not draggable, optional dark theme. |
| | `SecureDialogFragment` | Base of the secure dialogs (backup, confirm, delete all, month/year picker). |
| Threads | `SecurityExecutor` | One background thread (`DigitalDiary-security`) for hashing and decryption, results on the main thread. |

## Data model

### `DiaryEntry` (table `diary_table`)

| Java field | Column | Type in DB | Default (constructor) | Meaning |
|---|---|---|---|---|
| `mId` (public, `@PrimaryKey`, `@NonNull`) | `id` | TEXT (UUID) | `UUID.randomUUID()` | Row ID |
| `mGroup` | `group` (indexed) | TEXT (UUID) | `DiaryEntry.FOLDER_GROUP` | `FOLDER_GROUP` for a month folder; the folder's `id` for an entry |
| `mText` | `text` | TEXT | `""` | Entry text (empty for folders), at most `MAX_TEXT_LENGTH` (200,000) chars |
| `mDesc` | `desc` | TEXT | `""` | Entry Title (empty for folders), at most `MAX_TITLE_LENGTH` (500) chars |
| `mDay` | `day` | INTEGER | `1` | Day of month, 1-31 |
| `mMonth` | `month` | INTEGER | `0` | Month, **0-based** (`0` = January, as in `java.util.Calendar`) |
| `mYear` | `year` | INTEGER | `2021` | Year |
| `mCreatedAt` (v2) | `created_at` | INTEGER NOT NULL DEFAULT 0 | `0` | First insert, epoch ms; 0 = unknown (rows from before v5.0) |
| `mUpdatedAt` (v2) | `updated_at` | INTEGER NOT NULL DEFAULT 0 | `0` | Last insert or update, epoch ms; 0 = unknown |
| `mFavorite` (v2) | `favorite` | INTEGER NOT NULL DEFAULT 0 | `false` | Starred |
| `mMood` (v2) | `mood` | INTEGER, nullable | `null` | 1-5 (`MOOD_MIN`..`MOOD_MAX`, Awful to Great) or none |

`group` is an SQL keyword, so the DAO queries quote it with backticks. Accessors are `getId`/`setId`, `getGroup`/`setGroup`, `getDesc`, `getText`, `getDay`, `getMonth`, `getYear`, `get/setCreatedAt`, `get/setUpdatedAt`, `isFavorite`/`setFavorite`, `getMood`/`setMood(Integer)` (throws on an out-of-range mood; `isValidMood(int)` checks first), and `isFolder()`. The repository stamps `created_at`/`updated_at` on insert when they are 0 and sets `updated_at` on update; `setFavorite` leaves `updated_at` alone.

The length limits are enforced by the editor (`InputFilter.LengthFilter`) and by import (`DiaryBackup.checkImportable`), in UTF-16 chars like `EditText`. They are not enforced by the database, so an entry written before v5.0 may be longer.

### Folders and entries share one table

There is no folder table. The hierarchy lives in the `group` column:

- A **month folder** is a row whose `group` is the sentinel `DiaryEntry.FOLDER_GROUP` (`843e44ed-6e97-4930-858f-12ead8dea0bf`). Only `month` and `year` matter. A new `DiaryEntry()` is a folder by default; `MonthPickerSheet` relies on that.
- An **entry** is a row whose `group` is its folder's `id`. `DayEditFragment` calls `setGroup(folderId)` on new entries.

Never change the sentinel: it is stored in every existing row and every backup file.

`UUID` fields are stored as their canonical TEXT form through `DiaryTypeConverters` (null stays null). Existing databases and backup files depend on this representation.

### `EntryDraft` (table `entry_draft`)

One unsaved editor draft per editor target, written by the editor's autosave. Public fields: `key` (`draft_key`, primary key), `folderId` (`folder_id`), `entryId` (`entry_id`, null = new entry), `title`, `text`, `year`, `month`, `day`, `mood`, `favorite`, `updatedAt` (`updated_at`). The key is `EntryDraft.keyFor(folderId, entryId)`: `"<folderId>/<entryId>"`, or `"<folderId>/new"` for a new entry; create one with `new EntryDraft(folderId, entryId)`. Saving a draft replaces the previous one for the same key. Drafts are never backed up; they are deleted with their entry (`delete`), their month (`deleteFolder*`) and by `deleteAll`.

### Query results (not tables)

- `FolderSummary`: a folder row (`@Embedded`) plus `entryCount`.
- `EntryPreview`: `id`, `group`, `title`, `preview` (the first `EntryPreview.PREVIEW_LENGTH` = 300 chars of the text, `substr` in SQL), `year`, `month`, `day`, `favorite`, `mood`, `createdAt`, `rowId`. Lists, search, the calendar and On this day use it, so a huge entry never has to be loaded into a list (a row bigger than the `CursorWindow` would fail the whole query).
- `EntryStat`: `year`, `month`, `day`, `mood`, `charCount` (`length(text)`), `wordCount` (approximate: spaces and line breaks of the trimmed text + 1), `favorite`, `createdAt`. No text.

Ordering: `getFolderSummaries` sorts newest month first. Preview queries sort by `year, month, day, created_at, rowid` (search and On this day newest first). `rowid` is SQLite's insertion order: for v5 rows it agrees with `created_at`; for older rows (`created_at` 0) it is the order they were written in, which export (`ORDER BY rowid`), import (file order) and month undo (`getFolderRowsNow ... ORDER BY rowid`) preserve. In memory, `EntryDateComparator.PREVIEWS` applies the same order; the `DiaryEntry` comparator has no rowid and falls back to the id text.

## Database version and migrations

- Database file: **`digital_diary.db`** (`DiaryRepository.DATABASE_NAME`). It was `digital_diary_table` under the old app ID; the new app ID is a fresh install, so the rename lost nothing. Do not rename it again without code that moves the old file, or Room will open a new, empty database.
- Schema **version 2** (v5.0; version 1 was v1.0-v4.0). `exportSchema = true`; Room writes each version's schema JSON to [app/schemas/](../app/schemas/) (configured with `room.schemaLocation` in [app/build.gradle](../app/build.gradle)), and the files are committed.
- `Migrations.MIGRATION_1_2` adds `created_at`, `updated_at`, `favorite` (`INTEGER NOT NULL DEFAULT 0`) and `mood` (nullable) to `diary_table`, creates `index_diary_table_group` and the `entry_draft` table (`Migrations.CREATE_ENTRY_DRAFT_V2`, copied from `2.json`). Existing rows keep their data with timestamps 0.
- `DiaryRepository` builds the database with `Room.databaseBuilder(...).addMigrations(Migrations.ALL).addCallback(DiaryRoomDatabase.SECURE_DELETE).build()`. There is no `fallbackToDestructiveMigration()`.
- `DiaryRoomDatabase.SECURE_DELETE` runs `PRAGMA secure_delete = ON` when the database opens, so SQLite overwrites deleted content with zeros instead of leaving it in free pages.

Consequences:
- Changing an entity without bumping `version` makes Room throw at start-up (schema hash mismatch).
- Bumping `version` without a `Migration` makes Room throw (no migration path). Do not add `fallbackToDestructiveMigration()`: it would wipe every diary on upgrade.

Procedure for a schema change:
1. Edit the entity (`DiaryEntry` or `EntryDraft`).
2. Increase `version` in `@Database` on `DiaryRoomDatabase` and build once, so Room exports the new `<version>.json`.
3. Write `MIGRATION_2_3` in `Migrations` and append it to `Migrations.ALL`. The SQL must produce exactly the schema Room expects: compare it with the `createSql` in the new JSON.
4. Add a case to `MigrationTest` (`MigrationTestHelper`: create version 2, insert rows, migrate, check the data and the schema).
5. Update the backup payload if the field should be backed up (see [Add a field to entries](#add-a-field-to-entries)).
6. Test the upgrade on a device that already has data from the previous release, not only on a fresh install.

`FolderSummary`, `EntryPreview` and `EntryStat` are query results, not tables, so changing them does not change the schema.

## DAO, repository and ViewModel methods

`AppViewModel` → `DiaryRepository` → `DiaryEntryDAO`. `AppViewModel` mirrors the repository (same names and signatures). Reads are Room `LiveData`. Writes run on the repository's single-thread executor and report through `DiaryRepository.ResultCallback<T>` (`onSuccess(T)`, `onError(Exception)`), always on the main thread; an exception on the executor is delivered to `onError` and never crashes the app. Most writes also have a fire-and-forget overload without a callback, which uses `ResultCallback.ignore()` (it logs only the exception's class name). Callbacks are not cancelled with the ViewModel: check `isAdded()` before touching views.

| `AppViewModel` / `DiaryRepository` | `DiaryEntryDAO` (SQL) | Used by |
|---|---|---|
| `insert(entry, cb<DiaryEntry>)` | `@Insert` (ABORT on duplicate id); stamps timestamps if 0 | `MonthPickerSheet` (new folder), `DayEditFragment` (new entry), `DayFragment` (entry Undo), `CalendarDaySheet` (create month) |
| `update(entry, cb<Boolean>)` | `@Update`; sets `updated_at`; `false` = row gone | `MonthPickerSheet` (change month), `DayEditFragment` |
| `delete(entry, cb<Boolean>)` | `@Delete` (one row) + `deleteDraftsForEntry` | `DayFragment`, `DayViewFragment`, `DayEditFragment` |
| `setFavorite(id, fav, cb<Boolean>)` | `UPDATE diary_table SET favorite` | `DayViewFragment` |
| `deleteFolder(id, cb<Integer>)` | ``DELETE ... WHERE `group` = :folderId OR id = :folderId`` + drafts | no caller since v5.0 (screens use the undo variant) |
| `deleteFolderForUndo(id, cb<List<DiaryEntry>>)` | `deleteFolderReturningRows`: `getFolderRowsNow` (`ORDER BY rowid`), delete, delete drafts, one transaction | `MonthFragment`, `DayFragment` |
| `restore(rows, cb<Integer>)` | `insertAllIgnoringConflicts` (one transaction, never overwrites) | `MonthFragment`, `DayFragment` (month Undo) |
| `deleteAll(cb<Void>)` (package-private in `AppViewModel`) | `deleteEverything` (both tables, one transaction), then WAL checkpoint, `VACUUM`, checkpoint | `SettingsFragment` |
| `countFolders(cb<Integer>)`, `countEntries(cb<Integer>)` | plain `COUNT(*)`; entries = every row that is not a folder (orphans and null groups included) | `SettingsFragment` (Delete all data) |
| `countEntriesOnDay(year, month, day, cb<Integer>)` | `COUNT(*)` of day entries with that date (month 0-based), in any folder | `WritingReminderReceiver` (Skip days I wrote) |
| `saveDraft(draft)` | `upsertDraft` (`REPLACE`) | `DayEditFragment` |
| `getDraft(folderId, entryId, cb<EntryDraft>)`, `getLatestDraft(cb)` | by key; newest by `updated_at` (null if none) | `DayEditFragment`, `DayFragment` |
| `clearDraft(folderId, entryId)` | `deleteDraft(key)` | `DayEditFragment`, `DayFragment` |
| `getEntry(id)` | `WHERE id = :id` | `DayFragment` (folder row, full row before a delete), `DayViewFragment`, `DayEditFragment`, `MonthPickerSheet` |
| `getEntryPreviewsInFolder(id)` | previews ``WHERE `group` = :folderId``, date order | `DayFragment` |
| `getAllFolders()` | `getAllFolders(FOLDER_GROUP)` | `MonthPickerSheet` ("already exists" check), `CalendarViewModel`, `CalendarDaySheet` |
| `getFolderSummaries()` | folders + `COUNT(*)` subquery, `ORDER BY year DESC, month DESC` | `MonthFragment`, `MainActivity` (backup reminder) |
| `search(query, filter)` | previews of day entries matching `LIKE :pattern ESCAPE '\'` on title or text, plus filters; newest first | `SearchViewModel`, `CalendarViewModel`, `CalendarDaySheet` |
| `onThisDay(month, day, year)` | previews of the same day in earlier years, newest first | `MonthFragment` |
| `statsRows()` | `EntryStat` rows of day entries, oldest first | `StatsFragment`, `SearchViewModel` (Year filter choices) |
| `entryDaysInMonth(year, month)` | distinct days with entries | no caller (the calendar needs per-day counts) |
| `getEntriesInFolder(id)`, `getAllEntries()`, `loadEntry`/`getEntryLiveData` | full rows | no caller |
| `exportEntries(sink, cb<Integer>)` | `getAllEntriesNow()` (`ORDER BY rowid`); result = number of day entries | `BackupViewModel` |
| `importEntries(source, cb<ImportResult>)` | one transaction: `getAllFoldersNow`, `getAllIdsNow`, `ImportPlanner`, `insertAllIgnoringConflicts` | `BackupViewModel` |

`SearchQuery.containsPattern(query)` escapes `%`, `_` and `\`, so they match literally; a blank query matches everything. `LIKE` is case-insensitive for ASCII only. `SearchFilter` is immutable (`NONE`, `withFavoritesOnly`, `withMood`, `withYear`).

`DiaryRepository.getInstance()` throws `IllegalStateException` if `init` has not run. `AppViewModel` has only a no-arg constructor (default factory). Every screen uses its own instance (`new ViewModelProvider(this)`), and `getEntry` returns a new `LiveData` per call, so screens call it once in `onCreate` and keep the result. `SearchViewModel` and `CalendarViewModel` call `DiaryRepository.getInstance()` directly.

`ResultCallback`, `BackupSource`, `BackupSink` and `ImportResult` are nested in `DiaryRepository`. `ImportResult` has `added` and `skipped` (day entries only) and `monthsMerged`, `monthsCreated`.

## Screens and navigation

### Activities

[AndroidManifest.xml](../app/src/main/AndroidManifest.xml) declares three activities, four activity-aliases and two receivers (`WritingReminderReceiver`, not exported; `WritingReminderRescheduler`, exported for system broadcasts). Permissions: `RECORD_AUDIO` (dictation), and for the daily writing reminder `POST_NOTIFICATIONS`, `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` (`maxSdkVersion="32"`) and `RECEIVE_BOOT_COMPLETED`. There is also a `<queries>` entry for `android.speech.RecognitionService`. There is no `INTERNET` permission. `allowBackup="false"`; [data_extraction_rules.xml](../app/src/main/res/xml/data_extraction_rules.xml) and [backup_descriptor.xml](../app/src/main/res/xml/backup_descriptor.xml) exclude every domain.

| Activity | Exported | Theme | Role |
|---|---|---|---|
| `LauncherDefault`, `LauncherNotes`, `LauncherCalculator`, `LauncherWeather` (`<activity-alias>`) | yes (`MAIN`/`LAUNCHER`) | — | Launcher entries targeting `LockScreenActivity`, each with its own label and icon. Only `LauncherDefault` is enabled in the manifest; `LauncherAliases` switches them. |
| `LockScreenActivity` | no | `Theme.DigitalDiary.Stealth` | Stealth PIN pad; starts setup on first run. |
| `PinSetupActivity` | no | `Theme.DigitalDiary` | First-run setup. |
| `MainActivity` | no | `Theme.DigitalDiary` | Hosts [activity_main.xml](../app/src/main/res/layout/activity_main.xml): a `CoordinatorLayout` (`main_root`) with an `AppBarLayout`/`MaterialToolbar` and the `NavHostFragment` (`R.id.nav_host_fragment`). |

`MainActivity.onCreate` applies the colour theme, sets `FLAG_SECURE`, creates the `BackupController` (it registers result launchers, so it must happen before `STARTED`), sets the Recents task description to the enabled alias, turns off the Recents screenshot on API 33+, sets `SOFT_INPUT_ADJUST_RESIZE`, calls `NavigationUI.setupActionBarWithNavController` with `monthFragment` as the only top-level destination, and adds the "Lock now" `MenuProvider` (`menu_lock.xml`, visible on the home destination only). Up (`onSupportNavigateUp`) is routed through the back dispatcher, so screens that intercept Back (the editor's "Discard changes?") also intercept Up. `onStart` shows the lock screen when `AppLock.isLocked()`, and otherwise makes the content visible; `onStop` hides it (see [Protection hooks](#protection-hooks-launcher-aliases-lock-now-privacy-cover-backup-reminder)).

### Navigation graph

[nav_graph.xml](../app/src/main/res/navigation/nav_graph.xml), start destination `monthFragment`:

```mermaid
flowchart LR
    Month["monthFragment<br/>MonthFragment (start)"]
    Sheet{{"monthPickerSheet (dialog)<br/>MonthPickerSheet<br/>folderId: UUID? = null"}}
    Day["dayFragment<br/>DayFragment<br/>folderId: UUID"]
    View["dayViewFragment<br/>DayViewFragment<br/>entryId: UUID"]
    Edit["dayEditFragment<br/>DayEditFragment<br/>folderId: UUID, entryId: UUID? = null,<br/>day: int = 0"]
    Settings["settingsFragment<br/>SettingsFragment"]
    Search["searchFragment<br/>SearchFragment<br/>query: String? = null"]
    Calendar["calendarFragment<br/>CalendarFragment<br/>year: int = -1, month: int = -1"]
    Stats["statsFragment<br/>StatsFragment"]

    Month -- openMonthAction --> Day
    Month -- editMonthAction --> Sheet
    Month -- openSettingsAction --> Settings
    Month -- openSearchAction --> Search
    Month -- openCalendarAction --> Calendar
    Month -- openStatsAction --> Stats
    Month -- "viewEntryAction<br/>(On this day)" --> View
    Sheet -- "openMonthAction<br/>(popUpTo sheet, inclusive)" --> Day
    Day -- addEntryAction --> Edit
    Day -- editEntryAction --> Edit
    Day -- viewEntryAction --> View
    Day -- editMonthAction --> Sheet
    View -- editEntryAction --> Edit
    View -- searchTagAction --> Search
    Search -- viewEntryAction --> View
    Calendar -- viewEntryAction --> View
    Calendar -- openMonthAction --> Day
    Calendar -- addEntryAction --> Edit
```

| Destination | Class | Safe Args arguments | Actions |
|---|---|---|---|
| `monthFragment` (start, label `@string/app_name`) | `MonthFragment` | none | `openMonthAction` → `dayFragment`; `editMonthAction` → `monthPickerSheet`; `openSettingsAction` → `settingsFragment`; `openSearchAction` → `searchFragment`; `openCalendarAction` → `calendarFragment`; `openStatsAction` → `statsFragment`; `viewEntryAction` → `dayViewFragment` |
| `monthPickerSheet` (`<dialog>`) | `MonthPickerSheet` | `folderId: UUID`, nullable, default `null` (null = create) | `openMonthAction` → `dayFragment`, `popUpTo` the sheet inclusive (closes the sheet) |
| `dayFragment` | `DayFragment` | `folderId: UUID` | `addEntryAction`, `editEntryAction` → `dayEditFragment`; `viewEntryAction` → `dayViewFragment`; `editMonthAction` → `monthPickerSheet` |
| `dayViewFragment` | `DayViewFragment` | `entryId: UUID` | `editEntryAction` → `dayEditFragment`; `searchTagAction` → `searchFragment` (`query` = the tag) |
| `dayEditFragment` | `DayEditFragment` | `folderId: UUID`; `entryId: UUID`, nullable, default `null` (null = new entry); `day: int`, default `0` (new entry only: day of month to preset; 0 = the usual default date) | none |
| `settingsFragment` (label `@string/title_settings`) | `SettingsFragment` | none | none |
| `searchFragment` (label `@string/title_search`) | `SearchFragment` | `query: String`, nullable, default `null` (initial search text) | `viewEntryAction` → `dayViewFragment` |
| `calendarFragment` (label `@string/title_calendar`) | `CalendarFragment` | `year`, `month: int`, default `-1` (= current month; month 0-based) | `viewEntryAction` → `dayViewFragment`; `openMonthAction` → `dayFragment`; `addEntryAction` → `dayEditFragment` |
| `statsFragment` (label `@string/title_stats`) | `StatsFragment` | none | none |

Fragment-to-fragment actions use `nav_enter` / `nav_exit` / `nav_pop_enter` / `nav_pop_exit`; the sheet actions have no animation. Destination labels become toolbar titles; `dayFragment` (the month) and `dayEditFragment` ("New entry" / "Edit entry") set their titles in code with `NavHelper.setTitle`. `CalendarDaySheet` is not a destination: it navigates with the calendar's actions through its parent fragment.

The Safe Args plugin generates `*Args` and `*Directions` classes at build time (for example `MonthFragmentDirections.openMonthAction(folderId)`, `DayFragmentArgs.fromBundle(...).getFolderId()`). Optional arguments are set on the action object (`action.setFolderId(...)`, `action.setEntryId(...)`, `action.setDay(...)`). Renaming an ID, action or argument renames these methods; rebuild after editing the graph. A fragment's `SavedStateHandle` is pre-filled with its nav arguments, so a ViewModel must not keep its own state under an argument's name (see [Known quirks](#known-quirks)).

### `NavHelper`

- `navigate(fragment, directions)` navigates only if the current destination has that action, so double taps or taps while a sheet is opening are ignored. All screens navigate through it.
- `postMessage(fragment, message)` (or `postMessage(fragment, destinationId, message)`) puts a message in the previous back-stack entry's `SavedStateHandle`; `showMessages(fragment, view)` (called in `onViewCreated` by `MonthFragment`, `DayFragment`, `DayViewFragment`) shows it as a Snackbar. Used for "Entry added", "Entry updated" and "Entry deleted".
- `snackbar(...)` builds a Snackbar that is dismissed when the fragment's view is destroyed.
- `setTitle(fragment, title)` sets the support action bar title.

Going back is `NavHostFragment.findNavController(this).popBackStack()`; deleting from the editor pops to `dayFragment` (skipping the deleted entry's view).

### Dialogs and sheets outside the graph

| Shown by | What | How |
|---|---|---|
| `MonthFragment`, `DayFragment`, `DayViewFragment`, `DayEditFragment`, `SettingsFragment` | Delete month / delete entry / discard / restore draft / entry or month gone / change app icon | `ConfirmDialogFragment` in the child fragment manager; result through the Fragment Result API (survives rotation) |
| `SettingsFragment` | Final "Delete all data?" with Export first | `DeleteAllDialogFragment` |
| `DayEditFragment` | Dictation permission rationale and "Open settings" | `Dialogs.show(Dialogs.builder(...))`: plain `AlertDialog`s, not restored after rotation |
| `MonthFragment`, `DayFragment` | Row menus (`menu_month_row`, `menu_entry_row`) | `PopupMenu` |
| `DayEditFragment` | Date picker | `MaterialDatePicker` in the child fragment manager (tag `datePicker`), re-attached after rotation |
| `CalendarFragment` | Day sheet; month/year picker | `CalendarDaySheet` (`SecureBottomSheet`), `MonthYearPickerDialog` (`SecureDialogFragment`), child fragment manager |
| `SettingsFragment` | Theme, App icon and Backup reminder choices | `SecureListPreferenceDialog` |
| `PinFlows` | `PinSheet`, `SecurityQuestionSheet` (EDIT) | Activity fragment manager; result via Fragment Result API (`PinFlows.RESULT_OK`) |
| `LockScreenActivity` | `SecurityQuestionSheet` (RECOVER) | Hold-to-recover on the pad |
| `BackupController` | `BackupPasswordSheet`, `BackupConfirmDialog`, `BackupProgressDialog` | Driven by `BackupViewModel.getState()` |

`ConfirmDialogFragment.builder(requestKey).title(...).message(...).positiveButton(...).destructive(true).payload(bundle).show(getChildFragmentManager(), tag)`; listen with `setFragmentResultListener(requestKey, ...)` on the same fragment manager and read `isConfirmed(result)` and `payload(result)`. Negative, Back and outside taps deliver "not confirmed". For a dialog that Back must not dismiss, call `build()`, then `setCancelable(false)` and `show` yourself (the editor's restore-draft and entry-gone dialogs do this, so a draft is never thrown away by accident). The payload carries what the answer needs (a folder id, a title), because the fragment that asked may have been recreated.

Toolbar menus are added with `MenuProvider` tied to the view lifecycle: `menu_month` (Search, Calendar, Settings as icons; Statistics in the overflow), `menu_lock` (Lock now, added by `MainActivity`, home only, `orderInCategory` 900 so it moves to the overflow first), `menu_day` (Change month, Delete month), `menu_day_view` (Favourite, Edit, Delete), `menu_day_edit` (Favourite, Save, Delete).

### What each screen does

- **`MonthFragment`**: a `ConcatAdapter` of the On this day card (header, hidden when empty; see [Discover](#discover-search-calendar-on-this-day-and-statistics)) and the months from `getFolderSummaries()` (`item_month.xml`: badge, "March 2026", entry count). Row tap → `openMonthAction`; ⋮ or long press → Change month (`editMonthAction` with `folderId`) or Delete month (`ConfirmDialogFragment` with the count, payload = folder id and title; then `deleteFolderForUndo` and a Snackbar whose Undo calls `restore`). The "New month" extended FAB → `editMonthAction()` (create). Toolbar: Search, Calendar, Settings, Statistics. `shrinkFabOnScroll` collapses the FAB while scrolling down (shared with `DayFragment`).
- **`MonthPickerSheet`**: year field with ‹ › (1-9999) and a 4×3 grid of checkable month buttons (`item_month_button.xml`). Observes `getAllFolders()` to detect a month that already exists: in create mode the button turns into "Open" and opens it; in change mode Save is disabled. Create inserts a `new DiaryEntry()` and navigates with `openMonthAction`; Save updates the folder (its entries keep their dates) and dismisses. Create/Save is disabled from the first tap until the write's callback, and re-enabled with an error if it fails. Selection survives rotation (instance state). Window secured in `onStart`.
- **`DayFragment`**: observes the folder row (title, empty-state text) and `getEntryPreviewsInFolder`, sorted with `EntryDateComparator.PREVIEWS`. Cards (`item_entry.xml`) show day, weekday, Title or "Untitled", mood, star, preview, and the full date when the entry is outside the month. Tap → `viewEntryAction`; FAB / "Write first entry" → `addEntryAction`; long press → Edit (`editEntryAction`) / Delete; swipe left or right (`ItemTouchHelper`) → delete with Undo (the full row is read with `getEntry` first, so Undo re-inserts it unchanged). Edit and Delete are also accessibility actions. A draft card (`card_draft`) offers Continue / Discard for an unsaved draft (see [Writing](#writing-editor-drafts-and-entry-view)). Toolbar: Change month, Delete month (confirm, `deleteFolderForUndo`, pop, Undo Snackbar).
- **`DayViewFragment`**: full date (`DateLabels.fullDate`), selectable Title and text, a meta line ("Good · 312 words · 2 min read"), `#tag` chips (`chips_tags`; tap → `searchTagAction`). Favourite → `setFavorite`; Edit → `editEntryAction(entry.getGroup())` with `entryId`; Delete → confirm, delete, post "Entry deleted", pop.
- **`DayEditFragment`**: see [Writing](#writing-editor-drafts-and-entry-view).
- **`SearchFragment`, `CalendarFragment`, `StatsFragment`**: see [Discover](#discover-search-calendar-on-this-day-and-statistics).
- **`SettingsFragment`**: Security (Change PIN / security question → `PinFlows`; Lock now → `MainActivity.lockNow`; Private keyboard switch), Privacy (App icon → confirmation, then `LauncherAliases.apply`), Reminders (daily writing reminder, see [Daily writing reminder](#daily-writing-reminder)), Backup (Export / Import → `BackupFlows`, Export's summary shows the last backup; Backup reminder list), Appearance (Theme → `ThemePrefs.apply`, AppCompat recreates the activities; Colour theme → `ColourThemeSheet`), Data (Delete all data), About (`BuildConfig.VERSION_NAME`). **Delete all data** counts with `countFolders` / `countEntries` (a plain `COUNT(*)`, so entries whose month is missing are included): if both are 0 it says the diary is already empty; otherwise `PinFlows.requirePin(..., REQUEST_DELETE_ALL, ...)`, then it counts again and shows `DeleteAllDialogFragment` with the numbers and an "Export first" button. A failed count shows `delete_all_count_failed`. The Delete-all title is set in code (red), which is why it has no `android:title` in [settings.xml](../app/src/main/res/xml/settings.xml).

## Lock screen and first-run setup

Details (storage, lockout tables, reboot handling, reset tokens, accessibility) are in [SECURITY.md sections 2-4 and 6](SECURITY.md#2-credential-storage). Summary:

```mermaid
flowchart TD
    Launcher["Launcher icon<br/>(LauncherDefault or a disguise alias)"] --> Lock["LockScreenActivity"]
    Lock -- "PinManager.isPinSet() == false" --> Setup["PinSetupActivity<br/>welcome → choose PIN → confirm →<br/>practice (optional) → security question → done"]
    Setup -- "setInitialCredentials, AppLock.markUnlocked<br/>(NEW_TASK | CLEAR_TASK)" --> Main["MainActivity"]
    Lock -- "digits + tap middle strip<br/>verifyPin on SecurityExecutor" --> Check{"Result"}
    Check -- "OK" --> Unlocked["onUnlocked(): AppLock.markUnlocked"]
    Check -- "WRONG" --> Toast["toast 'Incorrect PIN'<br/>(+ forgot hint from 2nd failure)"]
    Check -- "lockout (WRONG with wait, LOCKED_OUT)" --> Close["toast 'Try again in …' + forgot hint;<br/>launch mode: finishAffinity()<br/>relock mode: moveTaskToBack(true)"]
    Lock -- "hold strip 2 s, no digits" --> Recover["SecurityQuestionSheet (RECOVER)<br/>answer → new PIN twice → resetPin"]
    Recover -- "REQUEST_RECOVERED" --> Unlocked
    Unlocked -- "launch mode<br/>(NEW_TASK | CLEAR_TASK)" --> Main
    Unlocked -- "relock mode" --> Finish["finish(): back to the screen underneath"]
    Main -- "onStart while AppLock.isLocked()<br/>(also after Lock now)" --> Relock["LockScreenActivity (EXTRA_RELOCK)"]
```

- **`AppLock`** keeps a static `sLocked` flag: `true` in a new process, cleared by `markUnlocked()`, set again when `ProcessLifecycleOwner` reports the app stopped (about 700 ms after the last activity stops, so rotation does not lock). Nothing is persisted.
- **`AppLock.lockNow()`** sets the flag at once and withdraws a pending file-picker skip; `MainActivity.lockNow()` then hides the content and starts the lock screen in relock mode.
- **Relock mode** is used when `EXTRA_RELOCK` is set (`LockScreenActivity.newRelockIntent`, from `MainActivity.onStart`) or when the lock screen is not the task root (a launcher alias tapped while the diary task is alive). In relock mode Back calls `moveTaskToBack(true)` instead of uncovering the diary, and so does a lockout (bug B1: before v5.0 it called `finishAffinity()`, which destroyed `MainActivity` and the entry being written; the lockout is persisted, so the wait still applies when the user returns). In launch mode (cold start, nothing underneath) a lockout still closes the task.
- The stealth pad turns off the default focus highlight (API 26+), which otherwise drew a grey overlay on the black screen after a key event. On API 31+ `values-v31/themes.xml` makes the system splash of `Theme.DigitalDiary.Stealth` black with no icon.
- **`AppLock.launchExternal(runnable)`** sets a one-shot skip so returning from a system file picker does not ask for the PIN; it is ignored if the user was away longer than `SKIP_LOCK_MAX_AWAY_MS` (2 minutes). `AppLock.isLocked()` applies that limit itself, because on API 29+ the process "foreground" event can arrive after `MainActivity.onStart()` has already asked whether to lock. Every picker callback calls `cancelSkipNextLock()` first. Use the same pattern for any new trip to another app.
- **`PinPadView`** has three modes: `MODE_STEALTH` (lock screen, draws nothing; zones in `STEALTH_ZONES`), `MODE_PRACTICE` (outlined zones on black: setup practice and the welcome/done diagrams) and `MODE_VISIBLE` (normal keypad in sheets and setup). Holding the check key for `HOLD_TO_RECOVER_MS` (2000 ms) calls `Listener.onCheckHeld()`.
- **`PinManager`** (`PinManager.get(context)`) is the only class that reads or writes `security_prefs`. Hashing methods are `@WorkerThread`; screens run them through `SecureTaskViewModel` on `SecurityExecutor`.
- **Secrets** are `char[]` in ViewModels (`PinBuffer`), wiped after use, never in a `Bundle`, `Intent` or log. After process death security screens restart at their first step.
- **`PinFlows.requirePin`** is how other features ask for the PIN (Settings' delete-all uses it). Wrong PINs there count towards the same lockout.
- Details of Lock now, the privacy cover and the disguised icon: [SECURITY.md section 8](SECURITY.md#8-protect-features-v50).

## Backup export and import

Format, key derivation, limits and error reasons are specified in [SECURITY.md section 5](SECURITY.md#5-encrypted-backup-format-ddbackup-version-1). The payload is the CSV produced by `DiaryBackup`, gzip-compressed by `BackupFiles` and sealed by `BackupCrypto`.

**Payload (header v2, since v5.0):**

```
"day","month","year","id","group","desc","text","created_at","updated_at","favorite","mood"
```

Every field is quoted, quotes are doubled, lines end with `\n`. `favorite` is `0`/`1`, `mood` empty or `1`-`5`, timestamps integers >= 0. The v2.0-v4.0 header (`HEADER_V1`, the first seven columns) and legacy `==>>` files are still read, with defaults for the new columns; the header decides how many fields each row must have. Drafts are not backed up. `DiaryBackup` has its own RFC 4180 writer and parser (`writeRecord`, `parseCsv`; opencsv was removed in v5.0): reading accepts quoted and unquoted fields and `\n`, `\r\n` or `\r` line ends (kept as `\n` inside quotes), and rejects an unterminated quote or text after a closing quote. An empty `group` in a row is repaired with a fresh random folder id that matches nothing, so the import treats the entry as an orphan (below) instead of crashing.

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
    R->>R: getAllEntriesNow (ORDER BY rowid), BackupFiles.createEncrypted,<br/>write, read back, verify (delete on failure)
    R-->>VM: day-entry count → toast "Backup saved (N entries)",<br/>PrivacyPrefs.setLastBackupAt
    S->>C: BackupFlows.startImport
    C->>C: AppLock.launchExternal(OpenDocument "*/*")
    C->>VM: readImportFile(uri)
    VM->>Sec: readAll (64 MiB cap), isEncrypted?
    alt encrypted .ddbackup
        VM-->>C: AWAITING_PASSWORD → BackupPasswordSheet (IMPORT)
        C->>VM: submitImportPassword
        VM->>Sec: BackupFiles.readEncrypted (WRONG_PASSWORD keeps the sheet open),<br/>DiaryBackup.checkImportable
    else plain v2 CSV or v1 ==>> file
        VM->>Sec: parse, DiaryBackup.checkImportable
        VM-->>C: AWAITING_CONFIRM → BackupConfirmDialog
        C->>VM: confirmPlainImport
    end
    VM->>R: importEntries (ImportPlanner, insertAllIgnoringConflicts)
    R-->>VM: ImportResult → toast "Imported: N added, M already present[. Months merged with yours: K]"
```

- `BackupViewModel` is Activity-scoped and exposes a `State` (`IDLE`, `AWAITING_EXPORT_LOCATION`, `EXPORTING`, `READING`, `AWAITING_PASSWORD`, `DECRYPTING`, `WRONG_PASSWORD`, `AWAITING_CONFIRM`, `IMPORTING`) plus one-shot `Message`s. `BackupController` shows whichever sheet or dialog the state needs, so the flow survives rotation; the sheets and dialogs dismiss themselves when the state moves on.
- If the process dies while the "save" picker is open, the export password is gone: the export is abandoned with "The backup was interrupted" and the created document is deleted.
- **Import checks** (`DiaryBackup.checkImportable`) run right after parsing (before the "Import N entries?" dialog for plain files, right after decryption for encrypted ones). They reject the whole import, nothing written and nothing truncated, if any row's title or text is longer than `MAX_TITLE_LENGTH` / `MAX_TEXT_LENGTH` (`ENTRY_TOO_LONG`) or a day entry's date does not exist (`INVALID_DATE`: no 31 February, 29 February only in leap years). The message names the entry's date (`BackupException.getDetail()`), never its text. Month folder rows are checked for length only. `DiaryBackup.read` itself stays a format check, because export verification reads the file back with it: a diary that already holds an over-long pre-v5 entry can still be backed up.
- **Import planning.** `DiaryRepository.importEntries`, in one transaction, reads the existing month folders and ids and asks `ImportPlanner` (pure Java) which rows to insert. A row whose id already exists is never written. Every incoming month folder is mapped to a final folder: itself, an existing folder for the same month/year (if the database already has several, the one with the smallest id text), or an earlier folder for that month in the same file. Each new entry is pointed at its folder's final folder. An entry whose folder is neither in the file nor in the database (or whose `group` is not a folder) goes into the folder of its own month/year, created if needed with `created_at`/`updated_at` = now. Rows are inserted in file order, folders first, with `OnConflictStrategy.IGNORE`; existing rows are never changed. `ImportResult` counts day entries (`added`, `skipped`) and months (`monthsMerged`, `monthsCreated`). A month counts as merged only if at least one added entry lands in it, so re-importing the same backup reports no merge.
- No storage permission is needed; the pickers grant access to one document. `BackupController.suggestedFileName` gives `DigitalDiary-yyyy-MM-dd.ddbackup`.

## Writing: editor, drafts and entry view

**Editor state.** `DayEditFragment` keeps the form (date, mood, star, loaded flag, initial values, length limits, current prompt) in instance fields saved in the instance state, plus a fragment-scoped `EditorState` ViewModel for what must survive a rotation while a write is in flight: `saving` and the one-shot save outcome (`SAVED_NEW`, `SAVED_UPDATE`, `ENTRY_GONE`, `FAILED`). Repository callbacks capture only that ViewModel and `AppViewModel`, never the fragment, so a result that arrives during a rotation is handled by the new view. The editor closes only on success. A failure shows "Couldn't save. Your text is kept as a draft." with Retry. If `update` reports the row gone, a dialog offers Save as new; if the month is gone, it says so and the user can copy the text or discard (B9). New entries wait for the folder row to pick the default date (`DateLabels.defaultEntryDate`, or the `day` argument from the calendar). A new entry with no Title, text, mood or star is discarded instead of saved.

**Drafts.** Autosave runs 1.5 s after any change (text, date, mood, star) and in `onStop`. It writes an `EntryDraft` only while the form differs from what was loaded, and clears it otherwise. It starts only after the stored draft has been dealt with (`mDraftChecked`), so a fresh form never overwrites an older draft before the user chooses. `DraftPolicy` (pure) decides what is offered: any content for a new entry; for an existing entry only a draft saved after the entry's `updated_at` that differs from it. The restore dialog is a non-cancelable `ConfirmDialogFragment` (Restore / Discard). `DayFragment` checks in `onResume` for a new-entry draft of its month, else the latest draft if it belongs to one of its entries, and shows the draft card. Continue sets `DayEditFragment.KEY_RESTORE_DRAFT` in its own back-stack `SavedStateHandle`; the editor reads (and removes) it in `onCreate` and restores without asking. Save success, Discard and delete clear the draft; the repository's single-thread executor keeps the order of these writes.

**Limits and keyboard.** Title and body have `InputFilter.LengthFilter`s of `DayEditFragment.MAX_TITLE_LENGTH` / `MAX_TEXT_LENGTH`, aliases of `DiaryEntry.MAX_TITLE_LENGTH` (500) / `MAX_TEXT_LENGTH` (200,000), widened to the stored length for an older, longer entry so nothing is cut. A "characters left" hint appears near the limit. Unless turned off (`PrivacyPrefs.isKeyboardLearningOff`, default on), both fields get `IME_FLAG_NO_PERSONALIZED_LEARNING`; the v4 `privateImeOptions` that hide Gboard's mic key stay.

**Words, prompts and tags.** `WordCount` counts runs of letters, digits and combining marks (joined by `' ’ - _`, and `. , :` between digits), and CJK/kana one per character; reading time is words / 200, rounded up. The editor shows the count (updated 250 ms after typing stops); the entry view shows "mood · words · reading time". The prompt chip (`view_editor_fields.xml`) appears on an empty entry and picks from `writing_prompts` (42 prompts in `strings_writing.xml`); Use puts the prompt in the Title (or at the top of the text). `HashtagParser` finds `#tag` at a word start (letters, digits, marks, `_`, any script, at least one letter, at most 50 chars), unique case-insensitively; `DayViewFragment` shows them as chips that open `searchFragment` with the tag.

**Mood and favourite.** `MoodPicker` is a row of five faces (`ic_mood_1`..`ic_mood_5`, names `mood_1`..`mood_5`: Awful, Bad, Okay, Good, Great) with single choice, tap-again-to-clear and state descriptions for TalkBack. The same names are used by search and statistics. The star is a toolbar toggle in the editor (part of the form) and in the entry view (`setFavorite` at once).

**Month delete with Undo** (month screen): `deleteFolderForUndo` returns the deleted rows; the screen pops back home and the Undo Snackbar is shown on the NavHostFragment's container (the month screen is gone by then), anchored to the home screen's FAB and dismissed on the next navigation. Undo calls `restore`.

## Discover: search, calendar, On this day and statistics

`SearchFragment`, `CalendarFragment` and `StatsFragment` are nav destinations reached from the home toolbar. Their UI state sits in small `SavedStateHandle` view models (`SearchViewModel`, `CalendarViewModel`) that call `DiaryRepository` directly; `StatsFragment` uses the shared `AppViewModel`. They read projections only (`EntryPreview`, `EntryStat`), so a very long entry never makes a query fail. All logic worth testing is in pure classes with JVM tests.

- **Search.** The field searches 250 ms after the last keystroke (at once with the keyboard's search key). Query and filters (Favourites, Mood, Year) live in `SearchViewModel`'s `SavedStateHandle` under `search_*` keys; a `switchMap` turns them into `search(query, filter)`. A blank query with no filter shows an idle prompt instead of listing everything. The `query` argument (for example `#trip` from a tag) pre-fills the field once. Cards show `DateLabels.mediumDate`, a star (`ic_star_small`), the title (or "Untitled") and a `SearchSnippet`: the first case-insensitive match in the 300-character preview, starting a few words before it with "…" when it is far in. The match is highlighted in bold on `colorPrimaryContainer`. The Year filter lists the years that have entries (from `statsRows`). The field honours the private keyboard setting.
- **Calendar.** `CalendarGrid` computes the blank cells, the rows (4-6) and the column order for any month and first day of the week, plus `epochDay`, `dayOfWeek`, `daysInMonth` (proleptic Gregorian). `CalendarFragment` draws the grid with plain Views: weekday headers from `Calendar.getFirstDayOfWeek()`, days with entries in a `colorPrimaryContainer` circle with a dot, today in a `colorPrimary` circle, and content descriptions such as "Today, Sunday 20 December, 2 entries". ‹ › and Today change the month; the title opens `MonthYearPickerDialog`. The shown month is saved state (`calendar_*` keys). The month's entries come from `search(null, year filter)` narrowed to the month, which gives both the marks and the per-day counts. A day with one entry opens it; other days open `CalendarDaySheet` with the day's entries and "Write an entry for this day" (`addEntryAction` with `day`). If the diary has no folder for that month the sheet offers "Create March 2026 and write", which inserts the folder (button disabled while writing) and opens the editor.
- **On this day.** A `ConcatAdapter` header on the home list, shown when `onThisDay(month, day, year)` has entries from earlier years: "1 year ago — Title" rows (title, else the start of the text, else "Untitled"), three at most, then "Show n more" / "Show less" (kept across rotation). It exists only inside the unlocked app.
- **Statistics.** `StatsFragment` observes `statsRows()` and computes `DiaryStats`: entries, approximate words, entries this year, favourites, current and longest streak (`StreakCalculator`: consecutive days by entry date, duplicates once; the current streak survives until the end of the day after the last entry; future-dated entries don't extend it), most active weekday, entries per month of this year (`MonthBarChartView`, theme colours, current month in `colorTertiary`, the full series in its content description) and a mood breakdown when moods exist. Rows with impossible dates count in the totals only.
- **Month delete with Undo** (home): `ConfirmDialogFragment` (payload = folder id and title), `deleteFolderForUndo`, Snackbar on the home view with Undo → `restore`.
- **Dates.** `DateLabels` formats every date in the UI and stays pure Java. Combined labels (`fullDate`, `mediumDate`, `shortDate`, `monthYear`, `dayMonth`, `weekdayDayMonth`) ask a `PatternSource` for the locale's pattern for a skeleton. On ART (`java.vm.name` = "Dalvik") the source is `AndroidDatePatterns` (cached `DateFormat.getBestDateTimePattern`); on the JVM it is `FIXED`, the British-style patterns the app used before, so JVM tests need no Android classes. A pattern that fails to format falls back to `FIXED`. Results: en-US "Sunday, December 20, 2026", en-GB "Sunday 20 December 2026", de-DE "Sonntag, 20. Dezember 2026".

## Protection hooks: launcher aliases, Lock now, privacy cover, backup reminder

The security side is specified in [SECURITY.md section 8](SECURITY.md#8-protect-features-v50); this is where it lives in the code.

- **Launcher aliases.** `LockScreenActivity` has no launcher intent filter and is not exported. The manifest declares four `<activity-alias>` entries targeting it (`LauncherDefault` enabled; `LauncherNotes`, `LauncherCalculator`, `LauncherWeather` disabled), with icons in `mipmap*/ic_launcher_{notes,calculator,weather}` and `drawable/ic_launcher_*_foreground`. `LauncherAliases` (enum `Option` mirrors the manifest; `LauncherAliasesTest` checks that) enables the chosen alias first and then disables the others with `setComponentEnabledSetting(..., DONT_KILL_APP)`, so there is never no launcher entry. The component state is the source of truth; `PrivacyPrefs.launcher_alias` mirrors it. `applyTaskDescription` sets the Recents label and icon to the enabled alias (called by `LockScreenActivity` and `MainActivity`). Launching through any alias on top of a running task still opens the lock screen in relock mode (`!isTaskRoot()`).
- **Privacy cover.** `MainActivity` makes `main_root` invisible in `onStop` (except for a configuration change) and whenever `onStart` finds the app locked; only an unlocked `onStart` shows it again. On API 33+ it calls `setRecentsScreenshotEnabled(false)`.
- **Lock now.** `menu_lock.xml` (home only) and Settings > Lock now call `MainActivity.lockNow()`: `AppLock.lockNow()`, hide the content, start the lock screen in relock mode.
- **Backup reminder.** On the home destination `MainActivity` shows a Snackbar with an Export action (through `NavHelper.snackbar` on the home fragment's view) when the diary has entries (counted from `getFolderSummaries()`) and `PrivacyPrefs.shouldShowBackupReminder` says so. The rule is pure and JVM-tested: never when the reminder is off, at most once a day (`backup_reminder_shown_at`), and a diary that was never backed up is measured from the first check (`backup_reminder_anchor_at`). `BackupViewModel` sets `last_backup_at` after a verified export; Settings shows it in the Export summary.
- **`PrivacyPrefs`** (default `SharedPreferences`, `PrivacyPrefs.get(context)`): `keyboard_learning_off` (boolean, default true), `last_backup_at` (long, 0 = never), `backup_reminder_days` (int stored as String, default 30, 0 = off), `launcher_alias` (String, default `"default"`), plus the two reminder bookkeeping keys above.

## Daily writing reminder

The privacy side is in [SECURITY.md section 10](SECURITY.md#10-daily-writing-reminder-v51).

- **Settings.** Settings > Reminders: a `SwitchPreferenceCompat` for `writing_reminder_enabled` (default off), "Reminder time" (`writing_reminder_minute_of_day`, an `int` of minutes after midnight, default 21:00, stored by `SettingsFragment` because no preference edits it) and "Skip days I wrote" (`writing_reminder_skip_if_written`, default on); the other two depend on the switch. The keys live in `WritingReminder` and `strings_reminder.xml`.
- **Switching on.** On Android 13+ without `POST_NOTIFICATIONS`, the change listener returns `false` and asks for the permission under `AppLock.launchExternal`; a grant turns the switch on. A denial, or notifications blocked by the user, shows a Snackbar whose Settings button opens the app's notification settings (also under `launchExternal`); if notifications are allowed when the user comes back, the switch turns on by itself. The summary says "Every day at …", or that notifications are off, plus the real-name caveat when a disguised icon is chosen. It is refreshed in `onResume`.
- **Time picker.** A `MaterialTimePicker` (12- or 24-hour from `DateFormat.is24HourFormat`), tag `reminderTimePicker`. It keeps no listener across rotation, so `onViewCreated` re-attaches the OK listener and the `FLAG_SECURE` observer to a restored picker.
- **Alarm.** `WritingReminder.schedule` computes `nextTriggerAt(now, minuteOfDay, zone)`: today's wall-clock time if still ahead, else tomorrow's, the time re-set after adding a day so a DST change keeps the wall-clock time (a time skipped by clocks going forward falls just after the jump). It uses `setExactAndAllowWhileIdle` when `canScheduleExactAlarms()` (always true before Android 12), else `setAndAllowWhileIdle`, whose window for an alarm a day away can be an hour. One `PendingIntent` (request code 1, `FLAG_IMMUTABLE`), so scheduling replaces the previous alarm.
- **Firing.** `WritingReminderReceiver` checks the switch, re-arms the next day first, then counts today's entries on the repository executor (`goAsync`) and calls `WritingReminder.show` when there are none (or on a query error). `show` checks `canNotify` (permission, app notifications, channel not blocked), creates the `writing_reminder` channel (default importance) and posts notification 1001: fixed title and text, `ic_notification_write`, `CATEGORY_REMINDER`, `VISIBILITY_PUBLIC`, auto-cancel, content intent = the package's launch intent (the enabled alias → lock screen).
- **Re-arming.** Alarms are lost on reboot and force stop, and an exact alarm is cancelled when the exact-alarm permission is revoked. `WritingReminderRescheduler` re-arms on `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` and `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`; `DiaryApplication` re-arms on every process start.

## Dictation

`DictationController` (`@RequiresApi(33)`) wraps `SpeechRecognizer.createOnDeviceSpeechRecognizer` in a segmented session: `EXTRA_SEGMENTED_SESSION` is set to `EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS` (5 min), passed as an `int` because Google's on-device service reads it with `getInt()` (a `long` reads as 0 and the service silently drops the segmented session). The complete-silence variant is not used because that service caps it at 10 s. The controller reports `onListening` / `onPartial` / `onFinalSegment` / `onStopped(StopReason, errorCode)`, stops itself after 5 minutes without speech, treats `onResults` as a final segment for recognisers without segmented sessions, and gives up 3 s after a stop if the recogniser never reports the end. `isAvailable(Context)` (API 33+ and `isOnDeviceRecognitionAvailable`) decides whether `DayEditFragment` shows the mic button.

`DictationText` (pure Java, unit-tested) computes where a phrase goes and the spacing and capitalisation around it: a selection is replaced; a space is added before the phrase unless it follows whitespace, and after it when the cursor was before a letter or digit; the first letter is capitalised at the start of the field, after a sentence end or after a new line.

`DayEditFragment` owns the `RECORD_AUDIO` request: a rationale dialog, then `RequestPermission` under `AppLock.launchExternal` (so the system dialog does not trigger the re-lock), a Snackbar on denial, and an "Open settings" dialog when permanently denied. A missing language pack is reported from the recogniser's error with a **Download** action (`triggerModelDownload`). Phrases go into the field that last had focus (Title or text) with `Editable.replace`, so they are ordinary, unsaved text. Dictation is cancelled in `onPause` (the phrase in progress is dropped) and the recogniser released in `onDestroyView`. Privacy: on-device recogniser only, no cloud fallback, no audio stored, recognised text never logged.

## Theming

Files: [values/themes.xml](../app/src/main/res/values/themes.xml), [values-v23/themes.xml](../app/src/main/res/values-v23/themes.xml), [values-v27/themes.xml](../app/src/main/res/values-v27/themes.xml), [values-v31/themes.xml](../app/src/main/res/values-v31/themes.xml), [values/colors.xml](../app/src/main/res/values/colors.xml), [values-night/colors.xml](../app/src/main/res/values-night/colors.xml), `values/bools.xml` / `values-night/bools.xml`.

```
Theme.Material3.DayNight.NoActionBar
  Base.Theme.DigitalDiary        colour roles, dialog and bottom-sheet overlays (values/themes.xml)
    Platform.Theme.DigitalDiary  system bars: black on API 21-22 (values),
                                 surface-coloured status bar on 23+ (values-v23),
                                 surface-coloured navigation bar too on 27+ (values-v27)
      Theme.DigitalDiary         used by the application, MainActivity and PinSetupActivity

Theme.Material3.Dark.NoActionBar
  Theme.DigitalDiary.Stealth     LockScreenActivity: pure black, no toolbar, in light and dark mode;
                                 values-v31 also makes the Android 12+ splash black with no icon
```

- **One theme, two palettes.** `Base.Theme.DigitalDiary` points every Material 3 colour role at `@color/md_theme_*`. `values/colors.xml` holds the light values and `values-night/colors.xml` the dark ones with the same names. Brand: indigo primary (`#3A3D5C` light), brick secondary (`#9E2A2B` light), warm surfaces. `@bool/light_system_bars` (true by day, false at night) picks dark or light system-bar icons on API 23+/27+.
- **Night mode** comes from `ThemePrefs`: the Theme `ListPreference` stores `system`, `light` or `dark` under key `theme` in the default `SharedPreferences`; `DiaryApplication` applies it at start-up and `SettingsFragment` when it changes. "System default" is `MODE_NIGHT_FOLLOW_SYSTEM` on API 29+ and `MODE_NIGHT_AUTO_BATTERY` below.
- **Widget styles** in `values/themes.xml`: `Widget.DigitalDiary.ExtendedFab` (secondary-coloured FABs), `.Button.Tonal`, `.ListCard`, `.MonthButton` (with the `res/color/month_button_*` state lists), `.EditorField`, `.DestructiveDialogButton`.
- **Overlays:** `ThemeOverlay.DigitalDiary.MaterialAlertDialog` (and `.Destructive`, red positive button, used by `Dialogs.destructive`), `ThemeOverlay.DigitalDiary.BottomSheetDialog` (edge-to-edge, `adjustResize`). `SecureBottomSheet.useDarkTheme()` switches a security sheet to Material 3's dark bottom-sheet theme (the RECOVER sheet over the black lock screen).
- **Colour themes.** A second appearance setting, Settings → Colour theme, chooses one of the `ColourTheme` values: Indigo (default), Wallpaper (API 31+ only), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine or Dracula. `ColourThemeSheet` stores the value under key `colour_theme` in the default `SharedPreferences` through `ThemePrefs.saveColourTheme`, then recreates the Activity. Each themed Activity (`MainActivity`, `PinSetupActivity`) calls `ThemePrefs.applyColourTheme(this)` first in `onCreate`, before `super.onCreate`, so restored dialogs and sheets get it too. That applies the theme's `ThemeOverlay.DigitalDiary.Palette.*` style with `Theme.applyStyle(overlay, true)`, or `DynamicColors.applyToActivityIfAvailable` for Wallpaper; Indigo applies nothing. The overlays live in `values/themes_palettes.xml` (light) and `values-night/themes_palettes.xml` (dark) under the same names, so they combine with the separate night mode. They replace only colour roles. An unknown value, or Wallpaper below Android 12, falls back to Indigo. `LockScreenActivity` never applies a colour theme. The previews read each palette from `ThemePrefs.previewContext`, a `ContextThemeWrapper` of `Theme.DigitalDiary` plus the overlay.
- Code and layouts use theme attributes (`?attr/colorPrimary`, `MaterialColors.getColor(...)`) rather than `@color/md_theme_*` directly. The v5 screens follow the same rule (`styles_discover.xml` has only theme-attribute styles; the calendar, chart, search highlight and mood faces read `colorPrimary`, `colorPrimaryContainer`, `colorTertiary` and friends at run time).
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
| Drawables | `ic_*` (Material icons, vector), `bg_*` (backgrounds), `ic_launcher_*_foreground` (disguise icons) | `ic_delete_forever`, `bg_month_badge`, `ic_mood_3`, `ic_star_small`, `bg_calendar_today` |
| Colours | `md_theme_*` Material 3 roles; `res/color/<widget>_*` state lists | `md_theme_surface_container`, `month_button_stroke` |
| Animations | `nav_enter` / `nav_exit` / `nav_pop_enter` / `nav_pop_exit` (navigation), `fade_in` / `fade_out` (lock screen and setup) | |
| Strings | `strings.xml`: `action_*`, `title_*`, `hint_*`, `empty_*`, `pref_*`, `pref_key_*` (untranslatable preference keys), plurals for counts. `strings_security.xml`: `security_*` and `backup_*`. v5 areas have their own files: `strings_writing.xml` (editor, drafts, mood, prompts), `strings_discover.xml` (search, calendar, On this day, statistics), `strings_protect.xml` (Lock now, App icon, backup reminder, private keyboard), `strings_data.xml` (titles of the v5 screens); also `strings_themes.xml`, `strings_dictation.xml` | `pref_key_theme`, `security_incorrect_pin`, `backup_error_damaged`, `mood_3`, `search_hint` |
| Dimensions, integers | describe the use; per-area files `dimens_writing.xml`, `dimens_discover.xml` and `integers_discover.xml` (with `values-land` variants) | `screen_padding`, `list_spacing`, `list_bottom_padding_for_fab` |

## Threading

| Where | What runs there |
|---|---|
| Main thread | All UI, `LiveData` observers, sorting previews (`EntryDateComparator.PREVIEWS`), `ResultCallback` / `SecurityExecutor.Callback` results. Search, calendar and statistics computations on the observed rows (`DiaryStats`, `StreakCalculator`, `SearchSnippet`) are small and run here too. |
| `DiaryRepository` single-thread executor | Every write (`insert`, `update`, `delete`, `setFavorite`, `deleteFolder*`, `restore`, `deleteAll` and its scrub), the counts, and draft reads and writes, in submission order. Backup export (one-shot read, encryption, writing, read-back verification) and the import's planning and transactional insert. Every task catches its exception and reports it through `onError` on the main thread. |
| Room's query executor | `LiveData` queries; results are re-delivered whenever `diary_table` changes, which is how lists refresh after a write. |
| `SecurityExecutor` (thread `DigitalDiary-security`) | PIN and answer hashing (`PinManager`, through `SecureTaskViewModel`), reading the import file, decrypting and parsing it, the import checks. One thread, so checks are serialised and the lockout counters stay consistent. |

Fragments observe with `getViewLifecycleOwner()`, so observers go away with the view. `MainActivity` observes the folder summaries with itself (backup reminder).

Because export encryption runs on the repository executor, writes submitted during an export (for example an entry saved right after tapping Export) wait until the export finishes. The editor's save waits for its callback, so it shows the saving state meanwhile.

## Tests

Run `./gradlew testDebugUnitTest` (JVM) and `./gradlew connectedDebugAndroidTest` (device or emulator). Counts are for version 5.1: **278 JVM tests in 25 classes**, all passing, and **46 instrumented tests in 10 classes** (all 45 passed for v5.0; for v5.1 the DAO and repository tests were re-run and pass). `./gradlew lintDebug` reports 0 errors.

| Test | Type | Tests | Covers |
|---|---|---|---|
| `AppLockTest` | JVM | 12 | Starts locked, re-locks after background, `skipNextLock` / `launchExternal` within and beyond `SKIP_LOCK_MAX_AWAY_MS`, cancel, `lockNow` (locks and withdraws a pending skip). Uses the package-private `onAppBackgrounded(nanos)` / `onAppForegrounded(nanos)` hooks. |
| `BackupCryptoTest` | JVM | 17 | `.ddbackup` v1: golden vector, round trips, header layout, NFC passwords, wrong password, tampering, truncation, unknown versions/algorithms, iteration limits, fresh salt and nonce, key wiping. |
| `BackupFilesTest` | JVM | 13 | Encrypted round trips (including the v2 columns), wrong password, authenticated-but-not-CSV, plain v2 CSV (with and without BOM) and v1 files, invalid UTF-8, file-size cap, gzip bomb. |
| `CalendarGridTest` | JVM | 10 | Blank cells and rows for any first weekday, six-row months, leap years, every month against `java.util.Calendar`, `epochDay` and weekdays, bad input. |
| `ColourThemeTest` | JVM | 5 | Stored value → palette, unknown values and Wallpaper below API 31 fall back to Indigo. |
| `CredentialHasherTest` | JVM | 14 | PBKDF2 vectors, record format, answer normalisation. |
| `DateLabelsTest` | JVM | 9 | Month, day and weekday labels with a fixed locale, combined labels through an injected `PatternSource`, fallback to `FIXED`, localised month names, UTC round trip, default entry date. |
| `DiaryBackupTest` | JVM | 34 | CSV round trip of tricky text, header v1 and v2 (defaults, bad values, row lengths), empty-group repair, own CSV parser edge cases, `checkImportable` (lengths, impossible dates, whole-list rejection, the message names the date), legacy `==>>`, rejection of bad files. |
| `DiaryStatsTest` | JVM | 5 | Empty diary, totals and breakdowns, streak across New Year, weekday ties, bad moods and word counts. |
| `DictationTextTest` | JVM | 18 | Insertion at the cursor: empty field, mid-word, after punctuation or a new line (capitals), whitespace (no double space), replacing a selection. |
| `DraftPolicyTest` | JVM | 8 | Which drafts are offered: content of a new-entry draft, mood or star alone, older/newer/equal drafts of an existing entry, unknown `updated_at`. |
| `EntryDateComparatorTest` | JVM | 9 | Ordering by year, month, day, then `created_at`, then id; `PREVIEWS` with `rowId` for pre-v5 rows. |
| `HashtagParserTest` | JVM | 11 | Tags in order, allowed characters, punctuation, `#` inside a word, numbers alone, case-insensitive duplicates, other scripts, line starts, over-long tags, `query`. |
| `ImportPlannerTest` | JVM | 15 | Merging into an existing month, re-import (also after a merge), duplicate months in a file or in the database, same month in another year, orphans (existing folder, new folder per month, folder from the file), ids taken by entries, duplicate ids, the folder sentinel. |
| `LauncherAliasesTest` | JVM | 6 | Exactly the default alias is enabled in the manifest, unique keys and names, unknown key → default, target component states for each choice, fallback when none is enabled. |
| `PinBufferTest` | JVM | 2 | Append/backspace/take, and that typing more than 12 digits never matches. |
| `PinManagerTest` | JVM | 27 | Setup, checks, wrong-PIN count, persisted lockouts (new instance, reboot), commit-before-hash, reset tokens, malformed records. |
| `PinRulesTest` | JVM | 5 | Length, digits, repeats, runs. |
| `PrivacyPrefsTest` | JVM | 10 | Defaults, keys, bad stored values, days since the last backup, the backup-due rule, the reminder (off, due, anchor for never-backed-up diaries, once a day). |
| `SearchQueryTest` | JVM | 6 | `LIKE` escaping of `%`, `_` and `\`, blank query, immutable `SearchFilter` builders. |
| `SearchSnippetTest` | JVM | 7 | Match near the start, case-insensitive and trimmed, deep matches with "…" at a word boundary, line breaks, no match. |
| `StreakCalculatorTest` | JVM | 11 | Empty, today only, runs ending today or yesterday (current) or earlier (broken), gaps, same-day duplicates, leap day, year boundary, future entries, input not modified. |
| `ThemePrefsTest` | JVM | 3 | `nightModeFor`: explicit Light/Dark, System default by API level, unknown values. |
| `WordCountTest` | JVM | 11 | Spaces, punctuation, apostrophes and hyphens, numbers, accents and combining marks, Devanagari, CJK per character, reading time. |
| `WritingReminderTest` | JVM | 10 | Next trigger later today, tomorrow, exactly now, year end, midnight, both DST changes, a time skipped by DST, invalid minutes, tolerant reading of stored values. |
| `ConfirmDialogFragmentTest` | Instrumented | 2 | A positive answer survives recreation; a negative answer is delivered. |
| `DateLabelsDeviceTest` | Instrumented | 2 | Locale-dependent full, short and month-year labels from `AndroidDatePatterns`. |
| `DayEditFragmentTest` | Instrumented | 2 | A newer draft is offered and restored; saving an entry deleted meanwhile offers Save as new. |
| `DayFragmentTest` | Instrumented | 2 | `FragmentScenario` with a `TestNavHostController`: the "New entry" FAB navigates to `dayEditFragment`; a new-entry draft shows the draft card. |
| `DiaryDaoTest` | Instrumented | 15 | In-memory Room: search (case, wildcards, filters, no folders), previews (truncation, tie-break), On this day, entry days, stats rows, `setFavorite`, delete-for-undo and restore, drafts, `deleteEverything`, null group, pre-v5 same-day order, counts with orphans, entries on one day. |
| `DiaryRepositoryTest` | Instrumented | 11 | Timestamps on insert/update, update of a deleted row, a failed write reported instead of crashing, undo, drafts, `setFavorite`, import merging months and re-homing an empty-group row, export count, counts and `deleteAll`. |
| `DiscoverScreensTest` | Instrumented | 5 | Calendar month from the arguments, default month, month across recreation; search pre-fills its query; statistics opens. |
| `LauncherAliasesDeviceTest` | Instrumented | 2 | Every alias targets the lock screen, which is not exported; switching leaves one launcher entry. |
| `MigrationTest` | Instrumented | 2 | `MigrationTestHelper` 1 → 2 keeps the data, applies defaults and adds the index; the migrated database opens with Room. |
| `SecurityCryptoDeviceTest` | Instrumented | 3 | RFC 6070 PBKDF2 vectors and the golden backup on the Android crypto provider; logs timings under the tag `SecurityCryptoTiming`. |

Test helpers: `FakeClock` (manually advanced `Clock`) and `InMemoryKeyValueStore` (can simulate failed commits) for JVM tests; `LiveDataTestUtil` for instrumented ones.

The security, backup, date, writing and discover logic is plain Java behind small interfaces (`KeyValueStore`, `Clock`, `DateLabels.PatternSource`) precisely so that it can be tested on the JVM; keep Android types out of those classes. The JVM tests use plain JUnit 4.13.2 (no Robolectric), so anything that touches `android.*` at run time needs an instrumented test.

Not covered by automated tests: the lock and setup activities, the backup UI flow, and most of the screens' UI beyond the cases above.

## How to make common changes

### Add a field to entries

1. **Entity.** Add a private field with `@ColumnInfo(name = "...", defaultValue = "...")`, a getter and setter, and a default in the `DiaryEntry` constructor.
2. **Migration.** Bump `version` to 3 in `DiaryRoomDatabase`, build so Room exports `3.json`, write `MIGRATION_2_3` in `Migrations` (`ALTER TABLE diary_table ADD COLUMN ...`, matching the JSON's `createSql`) and append it to `Migrations.ALL`. Add a case to `MigrationTest`. See [Database version and migrations](#database-version-and-migrations).
3. **Projections.** If lists, search or statistics need it, add it to `DiaryEntryDAO.PREVIEW_COLUMNS` / the `statsRows` query and to `EntryPreview` / `EntryStat`.
4. **Editor and drafts.** Add the view to `fragment_day_edit.xml` (or `view_editor_fields.xml`); in `DayEditFragment` fill it in `fillForm`, write it in `copyFormInto`, include it in `hasUnsavedChanges`, save any non-text value in `onSaveInstanceState`, and carry it through `buildDraft` / `applyDraft`. A new draft column is a schema change of `entry_draft` too; compare it in `DraftPolicy`.
5. **Display.** `fragment_day_view.xml` / `DayViewFragment.showEntry`; if it shows in the list, `item_entry.xml` / `DayFragment.EntryViewHolder.bind` and the `areContentsTheSame` check of `EntryListAdapter`.
6. **Backup payload.** Append the column to `DiaryBackup.HEADER`, `toRow` and `parseRow`, and keep reading the current header as an older one (as v5.0 does with `HEADER_V1`, filling defaults); otherwise every existing backup stops importing. Keep the legacy `==>>` reader at 7 fields. Do not change the `.ddbackup` container for this ([SECURITY.md, "Adding format version 2"](SECURITY.md#adding-format-version-2), step 5). If the value has limits, check them in `parseRow` or `checkImportable`.
7. **Older apps.** An older app that opens a backup with a newer header reports it as damaged (`BackupFiles.parseOpened` maps any CSV error to `DAMAGED`). If that matters, detect an unknown newer header and report `UNSUPPORTED_VERSION` instead.
8. **Tests.** Add cases to `DiaryBackupTest` (new header, old headers), `BackupFilesTest` and `MigrationTest`, and test the upgrade on a device with existing data.

### Add a screen or a sheet

1. Create the class and its layout (`fragment_*` for a screen, `sheet_*` for a bottom sheet). A plain bottom sheet extends `BottomSheetDialogFragment` and calls `SecureWindows.apply(getDialog())` in `onStart` (as `MonthPickerSheet` does), or extends `SecureBottomSheet` (as `CalendarDaySheet` and the security sheets do). Dialog windows do not inherit `FLAG_SECURE` from the Activity, so never skip this.
2. Add a `<fragment>` (screen) or `<dialog>` (sheet) destination to `nav_graph.xml`, with `<argument>`s and an `<action>` from each source. Copy the `nav_*` animations for screens; leave them off for sheets. A sheet that navigates on to a screen should `popUpTo` itself inclusive, like `monthPickerSheet`'s `openMonthAction`.
3. Give it an `android:label` (toolbar title) or set the title in code with `NavHelper.setTitle`.
4. Build once so Safe Args generates the `*Args` / `*Directions` classes.
5. Navigate with `NavHelper.navigate(this, SourceDirections.yourAction(...))`; return with `popBackStack()`, leaving a message with `NavHelper.postMessage` if the previous screen should show a Snackbar.
6. Get data from `new ViewModelProvider(this).get(AppViewModel.class)` and observe with `getViewLifecycleOwner()`. Keep UI state that must survive process death in a `SavedStateHandle` ViewModel, with keys that cannot collide with the destination's argument names. Add toolbar items with a `MenuProvider` on the view lifecycle, and confirmation dialogs with `ConfirmDialogFragment` (put what the answer needs in its payload). For writes, pass a `ResultCallback` and check `isAdded()` in it.
7. Strings go in the area's file (`strings_writing.xml`, `strings_discover.xml`, `strings_protect.xml`, ...; `strings_security.xml` for security/backup text). Use theme attributes only, never `@color/md_theme_*` or hex colours.
8. Keep 48 dp touch targets and content descriptions. R8 keeps every `Fragment` subclass with its no-arg constructor (`proguard-rules.pro`), so a new fragment needs no extra rule.

Something that is not part of the navigation (a flow callable from several places) can follow the `PinFlows` / `BackupFlows` pattern instead: a small static entry point that shows a `DialogFragment` on the Activity's fragment manager and returns results through the Fragment Result API or an Activity-scoped ViewModel.

### Change colours

- Edit the `md_theme_*` values in **both** `values/colors.xml` (light) and `values-night/colors.xml` (dark); keep the names identical. These are the Indigo palette.
- Other palettes are overlays in `values/themes_palettes.xml` and `values-night/themes_palettes.xml`. To add one, add the overlay in both files, a `ColourTheme` value and a label in `strings_themes.xml`. Keep text at WCAG AA contrast (4.5:1) on every surface level.
- Never reference `@color/md_theme_*` from layouts, styles or code: use theme attributes, or the overlays won't recolour it.
- If a surface changes between light and dark, check `@bool/light_system_bars` and the `Platform.Theme.DigitalDiary` overrides in `values-v23` / `values-v27`.
- Keep `Theme.DigitalDiary.Stealth` pure black: the lock screen must not flash a colour.
- Per-widget looks (FABs, cards, month buttons, destructive dialog button) are the `Widget.DigitalDiary.*` styles in `values/themes.xml`.

### Add a setting

1. Add a string key as `pref_key_<name>` with `translatable="false"` (in `strings.xml` or the area's strings file), plus title and summary strings.
2. Add the `Preference` (or `ListPreference`, `SwitchPreferenceCompat`, ...) to the right `PreferenceCategory` in [settings.xml](../app/src/main/res/xml/settings.xml), with an `ic_*` icon. Use `android:persistent="false"` for actions.
3. Stored values go in the default `SharedPreferences`. Follow `ThemePrefs` or `PrivacyPrefs`: a small class with the key, the allowed values and a pure function for the logic, unit-tested on the JVM (`PrivacyPrefs` takes a small `PrivacyPrefs.Store` interface, so `PrivacyPrefsTest` needs no Android). Apply it at start-up from `DiaryApplication` if needed.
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
- Release builds run R8 (`minifyEnabled`, `shrinkResources`). Room, lifecycle, navigation, preference and Material ship their own consumer rules; [proguard-rules.pro](../app/proguard-rules.pro) keeps fragment names and no-arg constructors (re-created by name after process death and named in `nav_graph.xml` / `settings.xml`), safe-args `fromBundle`, Serializable members, and strips `Log.v/d/i`. After adding a library or a class used by name (reflection, XML), build a release APK and try it on a device.
- Avoid new libraries where plain code will do (v5.0 replaced opencsv with a small CSV reader/writer in `DiaryBackup`); any library must be open source, offline and support `minSdk` 21.
- Verify with `./gradlew clean assembleDebug testDebugUnitTest assembleDebugAndroidTest lintDebug`, then `connectedDebugAndroidTest` on a device.

### Add a backup format version

- **Container change** (new KDF, cipher, header layout): follow [SECURITY.md, "Adding format version 2"](SECURITY.md#adding-format-version-2). v1 files must keep opening and the v1 golden vector in `BackupCryptoTest` / `SecurityCryptoDeviceTest` must stay unchanged.
- **Payload change** (new columns): version it in `DiaryBackup` by accepting both the old and the new header row, as in [Add a field to entries](#add-a-field-to-entries). The container stays v1.
- Map any new failure to a `BackupException.Reason` and give it a message in `BackupViewModel.messageFor` / `strings_security.xml`.

### Open another app's screen without re-locking

Leaving the app locks it. For a deliberate trip (a system picker, a share sheet), start it with `AppLock.launchExternal(() -> launcher.launch(...))` and call `AppLock.cancelSkipNextLock()` first thing in the result callback, as `BackupController` does.

## Known quirks

Found while reading the code; none of them breaks the app.

- **`SavedStateHandle` keys are prefixed.** A destination's `SavedStateHandle` is pre-filled with its nav arguments, so `SearchViewModel` and `CalendarViewModel` keep their state under `search_*` / `calendar_*` keys. A key named `year` or `month` in the calendar would read the argument's `-1` default as saved state.
- **The month-delete Undo of the month screen lives on the activity's container.** `DayFragment` pops back home before the Snackbar shows, so it is made on the NavHostFragment's container (Snackbar walks up to the activity's `CoordinatorLayout`), anchored to the home FAB, and dismissed by a destination listener on the next navigation. The home screen's own month delete uses its own view.
- **Same-day order uses `rowid`.** Entries on the same day are ordered by `created_at`, then `rowid`. Pre-v5 rows all have `created_at` 0, so their order is their insertion order, which export (`ORDER BY rowid`), import (file order) and month undo keep. The `DiaryEntry` comparator has no rowid and falls back to the id text; prefer the preview queries and `EntryDateComparator.PREVIEWS`.
- **Search highlights only within the preview.** A match beyond the first 300 characters is found, but its card shows the start of the preview without a highlight.
- **Length limits are not in the database.** An entry written before v5.0 can be longer than 200,000 characters; it still exports (export verification uses `DiaryBackup.read`, which does not check lengths), but `checkImportable` refuses that backup until the entry is shortened.
- **Unused code.** `entryDaysInMonth` (the calendar needs per-day counts, so it reads the month's previews), `getEntriesInFolder`, `getAllEntries`, `loadEntry` / `getEntryLiveData` and `deleteFolder` (both overloads; the screens use `deleteFolderForUndo`) have no caller in the UI. `getAllFolders` and `getEntriesInFolder` run the same SQL with different arguments.
- **The backup reminder counts entries from the folder summaries**, so entries whose month folder is missing (possible only with data imported before v5.0) are not counted there; Delete all data counts them.
- **Entries do not follow their month.** Changing a month's month or year updates only the folder row; the editor accepts dates outside the month and the card then shows the full date.
- **Plain alert dialogs** (`Dialogs`) close on rotation instead of being restored. Since v5.0 only dictation's permission dialogs use them.
- **Database not encrypted, small PIN keyspace, toasts and the file picker not covered by `FLAG_SECURE`**: see [SECURITY.md section 1](SECURITY.md#1-threat-model).
