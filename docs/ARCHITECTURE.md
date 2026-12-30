# Digital Diary architecture and developer guide

This guide describes how the app is built so that it can be changed safely. It describes version 6.1 of the app. Build instructions are in [BUILDING.md](BUILDING.md); the PIN, lockout, screen protection and backup encryption are specified in [SECURITY.md](SECURITY.md), which this guide links to rather than repeats.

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
- [Automatic backup, trash and text export](#automatic-backup-trash-and-text-export)
- [Writing: editor, drafts, tags and reading screen](#writing-editor-drafts-tags-and-reading-screen)
- [Discover: search, calendar, look back and statistics](#discover-search-calendar-look-back-and-statistics)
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
    ├── schemas/                Room schema JSON for each database version (1, 2, 3)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml     3 activities, 4 launcher aliases, 2 receivers, permissions, Android backup off
        │   ├── java/io/github/satyanshs/digitaldiary/
        │   │   ├── DiaryApplication, MainActivity          App start-up; single host Activity
        │   │   ├── MonthFragment, HomeAdapter, HomeRow,    Home screen and its sheets, month bottom sheet
        │   │   │   LookBack, LookBackSheet, DraftsSheet,
        │   │   │   MonthPickerSheet, ...
        │   │   ├── DayFragment, DayViewFragment,           Entries of a month, reading screen, editor
        │   │   │   EntryPages, DayEditFragment, TagsSheet,
        │   │   │   MoodPicker, ...
        │   │   ├── DraftPolicy, WordCount, HashtagParser,  Writing logic (drafts, word count, tags, dates)
        │   │   │   Tags, Days
        │   │   ├── SearchFragment, SearchFilter,           Search
        │   │   │   EntrySearch, TextFold, ...
        │   │   ├── CalendarFragment, CalendarGrid,         Calendar with moods, month and year view
        │   │   │   YearMoods, YearMoodsView, ...
        │   │   ├── StatsFragment, StatsCards, DiaryStats,  Statistics
        │   │   │   StatsPeriod, PeriodWords, ...
        │   │   ├── SettingsFragment, ThemePrefs,           Settings screen and its stored values
        │   │   │   PrivacyPrefs, LauncherAliases
        │   │   ├── WritingReminder, WritingReminder-       Daily writing reminder (alarm, notification)
        │   │   │   Receiver, WritingReminderRescheduler
        │   │   ├── ColourTheme, ColourThemeSheet, ...      Colour palettes and their picker
        │   │   ├── DictationController, DictationText      On-device dictation in the editor
        │   │   ├── NavHelper, Dialogs, DateLabels,         UI helpers
        │   │   │   ConfirmDialogFragment, ...
        │   │   ├── AppViewModel, DiaryRepository,          Data layer (Room)
        │   │   │   DiaryRoomDatabase, Migrations,
        │   │   │   DiaryEntryDAO, DiaryEntry, EntryDraft,
        │   │   │   TrashedEntry, EntryRow, ...
        │   │   ├── AppLock, LockScreenActivity,            Lock screen, first-run setup, PIN logic
        │   │   │   PinSetupActivity, PinManager, ...
        │   │   ├── PinFlows, PinSheet,                     PIN and security-question sheets
        │   │   │   SecurityQuestionSheet, ...
        │   │   ├── BackupFlows, BackupController,          Encrypted export/import
        │   │   │   BackupViewModel, BackupCrypto,
        │   │   │   BackupFiles, DiaryBackup,
        │   │   │   ImportPlanner, ...
        │   │   ├── AutoBackup, Upkeep, OwnBackups,         Automatic backup and daily upkeep
        │   │   │   PasswordBox, ...
        │   │   ├── TrashFragment, TextExport, ExportText,  Trash screen, saving entries as text or PDF
        │   │   │   ExportPdf, ...
        │   │   └── SecureWindows, SecureBottomSheet, ...   FLAG_SECURE helpers
        │   └── res/                    Layouts, menus, nav graph, themes (values, values-night,
        │                               values-v23, values-v27, values-v31), strings per area
        │                               (strings_home, strings_search, strings_stats, ...),
        │                               settings.xml, auto_backup.xml, launcher icons for the disguises
        ├── test/                       JVM unit tests (440 tests in 43 classes, plus FakeClock and InMemoryKeyValueStore)
        └── androidTest/                Instrumented tests (53 tests in 11 classes: DAO, repository, migration,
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
        UI["MonthFragment, MonthPickerSheet, DayFragment,<br/>DayViewFragment, DayEditFragment, SettingsFragment,<br/>AutoBackupFragment, TrashFragment"]
        Discover["SearchFragment, CalendarFragment, StatsFragment<br/>and their sheets and ViewModels,<br/>EntryPagesViewModel, LookBackSheet"]
        Logic["DraftPolicy, Tags, WordCount, EntrySearch, EntryPages,<br/>LookBack, CalendarGrid, YearMoods, MoodColours, StreakCalculator, DiaryStats"]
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
        Files["BackupWriter, BackupFiles,<br/>BackupCrypto, DiaryBackup"]
    end
    subgraph Auto["Automatic backup and text export"]
        Upkeep["Upkeep<br/>(once a day on opening, WorkManager)"]
        AutoB["AutoBackup<br/>OwnBackups, SafBackupFolder, PasswordBox"]
        AutoPrefs[("auto_backup<br/>SharedPreferences")]
        TextExp["TextExport, TextExportSheet,<br/>TextExportViewModel, ExportPeriod, ExportText, ExportPdf"]
    end
    subgraph Data["Data"]
        VM["AppViewModel"]
        Repo["DiaryRepository<br/>(singleton, write executor,<br/>ImportPlanner)"]
        DB["DiaryRoomDatabase v3<br/>digital_diary.db, Migrations"]
        DAO["DiaryEntryDAO"]
        Entity["DiaryEntry, EntryDraft, TrashedEntry,<br/>FolderSummary, EntryPreview, EntryRow, ..."]
    end
    App["DiaryApplication.onCreate()"]
    SecExec["SecurityExecutor<br/>(background thread)"]

    App --> Repo
    App --> AppLock
    App --> Helpers
    App --> Upkeep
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
    UI -- "AutoBackupFragment" --> AutoB
    UI -- "month, year" --> TextExp
    Discover -- "results" --> TextExp
    TextExp -- "loadRows" --> Repo
    Upkeep -- "runIfDue" --> AutoB
    Upkeep -- "purgeTrash" --> Repo
    AutoB --> AutoPrefs
    AutoB -- "BackupWriter" --> Files
    AutoB -- "readAllNow" --> Repo
    BVM -- "exportEntries / importEntries" --> Repo
    VM --> Repo
    Repo --> DB
    DB --> DAO
    DAO --> Entity
```

Every class, by area:

| Area | Class | Role |
|---|---|---|
| Start-up | `DiaryApplication` | `Application` subclass (manifest `android:name`). `onCreate` calls `DiaryRepository.init`, `AutoBackup.init`, `Upkeep.init`, `AppLock.init` and `ThemePrefs.applySaved`, and re-arms the daily writing reminder if it is on (a force stop drops alarms). |
| Activities | `LockScreenActivity` | Stealth PIN pad, started through the launcher aliases (not exported itself); first run hands over to `PinSetupActivity`. See [Lock screen](#lock-screen-and-first-run-setup). |
| | `ReminderTapActivity` | Shows nothing: takes the tap on the writing reminder to the lock screen, in the running task or a new one. |
| | `PinSetupActivity` | First-run setup (welcome, choose and confirm PIN, practice, security question, done). Not exported. |
| | `MainActivity` | Hosts the toolbar and the `NavHostFragment`; shows the home header (search field, Lock, Settings); re-shows the lock screen in `onStart` when locked; opens the entry a reminder tap asked for; implements `BackupHost`; owns Lock now, the privacy cover and the backup reminder. Not exported. |
| Screens | `MonthFragment`, `HomeAdapter`, `HomeRow` | Home: calendar and statistics cards, draft line, look back line, years with their months; Write button; month and year menus. |
| | `HomeSummary`, `HomePrefs` | Counts on the home cards (pure); years opened or closed and the ids of the last random entries. |
| | `LookBackSheet`, `LookBack` | Sheet with entries of this day and this week in earlier years and a random one; the pure rules for them. |
| | `DraftsSheet` | Sheet with all unsaved entries when there are several. |
| | `MonthPickerSheet` | Bottom sheet: create a month or change one's month/year. |
| | `DayFragment` | Entries of one month (previews); draft card; swipe/long-press delete with Undo; month delete with Undo. |
| | `DayViewFragment` | Reading screen: one entry per page, swiped by date; favourite, edit and delete for the page shown. |
| | `EntryPagesViewModel`, `EntryPages`, `FoundEntries` | Which entries can be swiped through and which one is shown (`EntryPages` is pure); hands over the entries found by Search. |
| | `EntryPageAdapter`, `EntryPageView` | The `ViewPager2` pages (date, title, meta line, tag chips, text) and the scrolling page view. |
| | `DayEditFragment` | Entry editor: date, tags, mood, star, Title, text, word count, prompts, dictation, draft autosave. Nested `EditorState` ViewModel. |
| | `TagsSheet` | Child sheet of the editor: add, remove and pick tags. |
| | `MoodPicker` | Custom view: five mood faces as a single-choice group that can be cleared; `labelFor(mood)` gives the name. |
| | `SearchFragment`, `SearchViewModel`, `SearchResultAdapter` | Search screen; query and filter in the ViewModel's `SavedStateHandle`; results found off the main thread. |
| | `SearchChips`, `SearchDatesSheet`, `SearchTagsSheet`, `SearchMoodsSheet`, `DateChoice`, `TagChoice` | The filter chips (order, labels) and the sheets behind them with their rows. |
| | `CalendarFragment`, `CalendarViewModel` | Month grid with the mood of each day, and the year view; page shown in saved state. |
| | `YearMoodsView`, `SwipeLayout` | The year as one grid of moods (custom view); reports sideways swipes. |
| | `CalendarDaySheet` | `SecureBottomSheet` with a day's entries and a button to write one for that day. |
| | `MonthYearPickerDialog` | Month/year (or year only) wheel dialog for the calendar title (`SecureDialogFragment`). |
| | `StatsFragment`, `StatsViewModel`, `StatsCards` | Statistics screen: period bar, figures computed on a thread of its own, and the cards. |
| | `StatsCardsSheet`, `StatsListSheet`, `StatsSilenceSheet` | Order and hide cards; all tags or hidden words; the longest silence. |
| | `StatsBarChartView`, `StatsLabels`, `StatsLayout`, `StatsPrefs` | Bar chart (custom view); periods in words; the cards shown and their order; the stored choices. |
| | `SettingsFragment` | `PreferenceFragmentCompat` on `res/xml/settings.xml`. |
| | `TrashFragment` | Deleted entries with the days left; restore or delete for good, one or all. |
| | `DeleteAllDialogFragment` | The final "Delete all data?" dialog with the counts (Delete / Export first / Cancel); survives rotation. |
| UI helpers | `NavHelper` | Guarded `navigate`, Snackbar messages for the previous screen, "Entry deleted" with Undo, Snackbars tied to a view's lifecycle, dynamic toolbar titles. |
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
| | `SecureListPreferenceDialog` | Material 3, `FLAG_SECURE` replacement for the `ListPreference` dialog (Theme, App icon, Backup reminder, automatic backup frequency). |
| Writing and discover logic (pure Java) | `DraftPolicy` | Whether a stored draft is worth offering. |
| | `WordCount` | Word count (letters/digits runs; CJK per character) and reading time (200 words a minute). |
| | `HashtagParser` | `#tags` in a text: word start, any script, at least one letter, at most 50 characters, unique case-insensitively. |
| | `Tags`, `TagUse` | Added tags: cleaning, the stored form, comparing (case and Unicode form ignored, accents not), joining them with the `#words` of the text; how often each tag is used. |
| | `Days` | Dates as one number, `20261230`; also works for impossible dates of old entries. |
| | `EntrySearch`, `SearchFilter`, `TextFold` | Finds entries in the loaded rows; immutable filters with a text form for nav arguments; text without case and accents. |
| | `SearchSnippet` | Snippet around the first match in the whole text, and the match range to highlight. |
| | `MoodColours` | The five mood colours, the circle and outline drawables and the faces. |
| | `CalendarGrid`, `YearMoods` | Month layout (blank cells, rows, column order for any first weekday) and date arithmetic (`epochDay`, `dayOfWeek`, `daysInMonth`); entries and mood per day of a year, usual mood of a month and of the year. |
| | `StreakCalculator`, `DayRun` | Current and longest streak of days with entries; runs of days with or without entries. |
| | `DiaryStats`, `StatsPeriod`, `StatsStep` | Every figure of the statistics screen for one period; the period; one bar of a chart. |
| | `PeriodWords`, `WordIndex`, `CommonWords` | Words that stand out in a period; which words are in which entries; English and Hindi words left out. |
| Data | `DiaryEntry` | Room entity `diary_table`, holding both month folders and entries. |
| | `EntryDraft` | Room entity `entry_draft`: one unsaved editor draft per entry or new entry. |
| | `TrashedEntry`, `TrashPreview` | Room entity `trash_table`: a deleted entry with its month and when it was deleted; its projection for the trash screen. |
| | `FolderSummary` | Query result: a folder row (`@Embedded`) plus `entryCount`. Not a table. |
| | `EntryPreview`, `EntryRow`, `EntryStat`, `EntryMood` | Query results: 300-character preview for lists; whole entry for search and statistics; dates and sizes without text; moods of a year. |
| | `WriteTarget` | What Write opens for a date: an unsaved entry, the day's latest entry or a new one. |
| | `DiaryEntryDAO` | Room DAO for all three tables. |
| | `DiaryRoomDatabase` | `@Database(version = 3, exportSchema = true)`; `SECURE_DELETE` open callback. |
| | `Migrations` | `MIGRATION_1_2`, `MIGRATION_2_3` and `ALL`. |
| | `DiaryTypeConverters` | `UUID` ⇄ TEXT, null-safe. |
| | `DiaryRepository` | Singleton; builds the database, runs writes, counts, drafts, trash and backup DB work on a single-thread executor with `ResultCallback`s. |
| | `AppViewModel` | Thin pass-through to the repository; each screen gets its own instance. |
| | `EntryDateComparator` | Sorts entries by date, then `created_at`, then id; `PREVIEWS` sorts `EntryPreview`s by date, `created_at`, `rowId`. |
| App lock | `AppLock` | Process-wide locked flag driven by `ProcessLifecycleOwner`; `lockNow`; `launchExternal` for the file pickers; `requestWrite` for the reminder. |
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
| | `BackupPasswordSheet` | Backup password sheet (export and automatic backup: password + confirm; import: one field). |
| | `BackupConfirmDialog` | "Unencrypted older backup" confirmation. |
| | `BackupProgressDialog` | Non-cancellable progress dialog. |
| | `BackupWriter`, `BackupTarget`, `UriFile` | Writes an encrypted file and reads it back, for the export and the automatic backup; the file as an interface and its document `Uri` version. |
| | `BackupFiles` | Entries ⇄ file bytes: gzip + encrypt, size caps, plain CSV/legacy reading. Pure Java. |
| | `BackupCrypto` | The `.ddbackup` v1 container (PBKDF2 + AES-256-GCM). Pure Java. |
| | `DiaryBackup` | The CSV payload (own RFC 4180 reader/writer, headers v3, v2 and v1, legacy `==>>` reader, validation, `checkImportable`). Pure Java. |
| | `ImportPlanner` | Decides which imported rows to insert and into which month folder (merge, orphans). Pure Java. |
| | `BackupException` | Failure reasons (`NOT_A_BACKUP`, `WRONG_PASSWORD`, `DAMAGED`, `ENTRY_TOO_LONG`, `INVALID_DATE`, ...). |
| Automatic backup | `AutoBackup` | Singleton: settings, state and problems, and the backup itself on its own thread. |
| | `Upkeep` | Purges the trash and runs a due backup, once a day when the app is opened and through WorkManager. |
| | `OwnBackups` | File names, keeps the newest five, deletes only files it made. Pure Java. |
| | `BackupFolder`, `SafBackupFolder`, `BackupFrequency` | The chosen folder (interface and Storage Access Framework version); daily, weekly or monthly. |
| | `PasswordBox` | Encrypts the stored password with a key in the Android Keystore. |
| | `AutoBackupFragment`, `AutoBackupViewModel`, `AutoBackupNotice` | Its settings screen (`res/xml/auto_backup.xml`), the changes made there, and the message on the home screen when backups fail. |
| Text export | `TextExport`, `TextExportSheet`, `TextExportViewModel` | Entry points (`start`, `startMonth`), sheet (dates, format, cover, warning, progress) and the work behind it. |
| | `ExportPeriod` | Shortcuts and own dates as a `SearchFilter`, the dates shown, file name and heading (pure Java). |
| | `ExportText`, `ExportPdf` | Which entries, months and text layout (pure Java); the journal on A4 pages. |
| Screen protection | `SecureWindows` | Sets `FLAG_SECURE` on an Activity or dialog window (unless `BuildConfig.SECURE_WINDOWS` is false). |
| | `SecureBottomSheet` | Base of the secure sheets: secure, fully expanded, not draggable, optional dark theme. |
| | `SecureDialogFragment` | Base of the secure dialogs (backup, confirm, delete all, month/year picker). |
| Threads | `SecurityExecutor` | One background thread (`DigitalDiary-security`) for hashing and decryption, results on the main thread. |
| | `LatestJob` | Runs only the newest piece of work and drops results that come too late (search). |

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
| `mTags` (v3) | `tags` | TEXT NOT NULL DEFAULT '' | `""` | Added tags in the form of `Tags.encode` (separated by `\n`). The `#words` of the text also count as tags, but are never stored here |

`group` is an SQL keyword, so the DAO queries quote it with backticks. Accessors are `getId`/`setId`, `getGroup`/`setGroup`, `getDesc`, `getText`, `getDay`, `getMonth`, `getYear`, `get/setCreatedAt`, `get/setUpdatedAt`, `isFavorite`/`setFavorite`, `getMood`/`setMood(Integer)` (throws on an out-of-range mood; `isValidMood(int)` checks first), `getTags`/`setTags`, and `isFolder()`. The repository stamps `created_at`/`updated_at` on insert when they are 0 and sets `updated_at` on update; `setFavorite` leaves `updated_at` alone.

The length limits are enforced by the editor (`InputFilter.LengthFilter`) and by import (`DiaryBackup.checkImportable`), in UTF-16 chars like `EditText`. They are not enforced by the database, so an entry written before v5.0 may be longer.

### Folders and entries share one table

There is no folder table. The hierarchy lives in the `group` column:

- A **month folder** is a row whose `group` is the sentinel `DiaryEntry.FOLDER_GROUP` (`843e44ed-6e97-4930-858f-12ead8dea0bf`). Only `month` and `year` matter. A new `DiaryEntry()` is a folder by default; `MonthPickerSheet` relies on that.
- An **entry** is a row whose `group` is its folder's `id`. Since v6.0 the repository sets it when it saves: the folder of the month of the entry's date, created if there is none (`saveNewEntry`, `saveChangedEntry`).

Never change the sentinel: it is stored in every existing row and every backup file.

`UUID` fields are stored as their canonical TEXT form through `DiaryTypeConverters` (null stays null). Existing databases and backup files depend on this representation.

### `EntryDraft` (table `entry_draft`)

One unsaved editor draft per entry or new entry, written by the editor's autosave. Public fields: `key` (`draft_key`, primary key), `folderId` (`folder_id`), `entryId` (`entry_id`, null = new entry), `title`, `text`, `year`, `month`, `day`, `mood`, `favorite`, `tags`, `updatedAt` (`updated_at`).

- `EntryDraft.forEntry(entryId, folderId)` has the key `"entry/<entryId>"`, so an existing entry has at most one draft.
- `EntryDraft.forNew(key)` has a key from `EntryDraft.newKey()`, `"new/<uuid>"`, so several new entries can be unsaved at once, also for months that don't exist yet. Its `folderId` is `FOLDER_GROUP`.
- Drafts from before v6.0 have other keys. They still work, because drafts of existing entries are looked up by `entry_id` and new ones by their date.

Drafts are never backed up. They are deleted when their entry is saved or deleted, with the month of an existing entry, and by `deleteAll`. The draft of a *new* entry stays when its month is deleted.

### `TrashedEntry` (table `trash_table`)

A deleted entry: the whole `DiaryEntry` (`@Embedded`, same `id`), the year and month of its folder (`folder_year`, `folder_month`) and `deleted_at`. Month folders are not kept; restoring creates the month again if it is gone. `KEEP_MILLIS` is 30 days, `daysLeft(deletedAt, now)` is what the trash screen shows. The trash is never backed up.

### Query results (not tables)

- `FolderSummary`: a folder row (`@Embedded`) plus `entryCount`.
- `EntryPreview`: `id`, `group`, `title`, `preview` (the first `EntryPreview.PREVIEW_LENGTH` = 300 chars of the text, `substr` in SQL), `year`, `month`, `day`, `favorite`, `mood`, `createdAt`, `rowId`. The month screen and the calendar use it. `TrashPreview` is the same idea for the trash.
- `EntryRow`: one entry with its whole text, `mood`, `favorite`, `tags` and `createdAt`. Search, statistics and look back load all of them and work in memory, because SQLite can't ignore accents or find `#words`. `allTags()`, `tagKeys()`, `foldedTitle()`, `foldedText()` and `words()` are worked out on first use and kept.
- `EntryStat`: `id`, `year`, `month`, `day`, `mood`, `charCount` (`length(text)`), `wordCount` (approximate: spaces and line breaks of the trimmed text + 1), `favorite`, `createdAt`. No text; used by the home screen.
- `EntryMood`: `month`, `day`, `mood`, for the calendar's year view.

Ordering: `getFolderSummaries` sorts newest month first. Entry queries sort by `year, month, day, created_at, rowid`, oldest first. `rowid` is SQLite's insertion order: for v5 rows it agrees with `created_at`; for older rows (`created_at` 0) it is the order they were written in, which export (`ORDER BY rowid`), import (file order) and month undo (`getFolderRowsNow ... ORDER BY rowid`) preserve. In memory, `EntryDateComparator.PREVIEWS` applies the same order; the `DiaryEntry` comparator has no rowid and falls back to the id text.

## Database version and migrations

- Database file: **`digital_diary.db`** (`DiaryRepository.DATABASE_NAME`). It was `digital_diary_table` under the old app ID; the new app ID is a fresh install, so the rename lost nothing. Do not rename it again without code that moves the old file, or Room will open a new, empty database.
- Schema **version 3** (v6.0; version 2 was v5.0-v5.1, version 1 was v1.0-v4.0). `exportSchema = true`; Room writes each version's schema JSON to [app/schemas/](../app/schemas/) (configured with `room.schemaLocation` in [app/build.gradle](../app/build.gradle)), and the files are committed.
- `Migrations.MIGRATION_1_2` adds `created_at`, `updated_at`, `favorite` (`INTEGER NOT NULL DEFAULT 0`) and `mood` (nullable) to `diary_table`, creates `index_diary_table_group` and the `entry_draft` table (`Migrations.CREATE_ENTRY_DRAFT_V2`, copied from `2.json`). Existing rows keep their data with timestamps 0.
- `Migrations.MIGRATION_2_3` adds `tags` (`TEXT NOT NULL DEFAULT ''`) to `diary_table` and `entry_draft` and creates `trash_table` (`Migrations.CREATE_TRASH_V3`).
- `DiaryRepository` builds the database with `Room.databaseBuilder(...).addMigrations(Migrations.ALL).addCallback(DiaryRoomDatabase.SECURE_DELETE).build()`. There is no `fallbackToDestructiveMigration()`.
- `DiaryRoomDatabase.SECURE_DELETE` runs `PRAGMA secure_delete = ON` when the database opens, so SQLite overwrites deleted content with zeros instead of leaving it in free pages.

Consequences:
- Changing an entity without bumping `version` makes Room throw at start-up (schema hash mismatch).
- Bumping `version` without a `Migration` makes Room throw (no migration path). Do not add `fallbackToDestructiveMigration()`: it would wipe every diary on upgrade.

Procedure for a schema change:
1. Edit the entity (`DiaryEntry`, `EntryDraft` or `TrashedEntry`; the trash embeds `DiaryEntry`, so a new entry column is a new column there too).
2. Increase `version` in `@Database` on `DiaryRoomDatabase` and build once, so Room exports the new `<version>.json`.
3. Write `MIGRATION_3_4` in `Migrations` and append it to `Migrations.ALL`. The SQL must produce exactly the schema Room expects: compare it with the `createSql` in the new JSON.
4. Add a case to `MigrationTest` (`MigrationTestHelper`: create version 3, insert rows, migrate, check the data and the schema).
5. Update the backup payload if the field should be backed up (see [Add a field to entries](#add-a-field-to-entries)).
6. Test the upgrade on a device that already has data from the previous release, not only on a fresh install.

The [query results](#query-results-not-tables) are not tables, so changing them does not change the schema.

## DAO, repository and ViewModel methods

`AppViewModel` → `DiaryRepository` → `DiaryEntryDAO`. `AppViewModel` mirrors most of the repository (same names and signatures); ViewModels, sheets and background code that need more call `DiaryRepository.getInstance()`. Observed reads are Room `LiveData`. Writes and one-time reads run on the repository's single-thread executor and report through `DiaryRepository.ResultCallback<T>` (`onSuccess(T)`, `onError(Exception)`), always on the main thread; an exception on the executor is delivered to `onError` and never crashes the app. Most writes also have a fire-and-forget overload without a callback, which uses `ResultCallback.ignore()` (it logs only the exception's class name). Callbacks are not cancelled with the ViewModel: check `isAdded()` before touching views.

| `DiaryRepository` | What it does (`DiaryEntryDAO`) | Used by |
|---|---|---|
| `insert(entry, cb<DiaryEntry>)` | `@Insert` (ABORT on duplicate id); stamps timestamps if 0 | `MonthPickerSheet` (new folder) |
| `update(entry, cb<Boolean>)` | `@Update`; sets `updated_at`; `false` = row gone | `MonthPickerSheet` (change month) |
| `saveNewEntry(entry, draftKey, cb<DiaryEntry>)` | one transaction: timestamps, the folder of its date's month (created if missing), insert, `deleteDraft` | `DayEditFragment` |
| `saveChangedEntry(entry, cb<Boolean>)` | one transaction: moves the entry to the folder of its date if the year or month changed, else leaves it where it is; update, `deleteDraftsForEntry`; `false` = row gone | `DayEditFragment` |
| `delete(entry, cb<Boolean>)` | one transaction: the stored entry goes to the trash, its drafts are deleted | `DayFragment`, `DayViewFragment`, `DayEditFragment` |
| `setFavorite(id, fav, cb<Boolean>)` | `UPDATE diary_table SET favorite` | `DayViewFragment` |
| `deleteFolderForUndo(id, cb<List<DiaryEntry>>)` | one transaction: entries to the trash, folder and drafts of its entries deleted; returns the rows (`getFolderRowsNow`, `ORDER BY rowid`) | `MonthFragment`, `DayFragment` |
| `restore(rows, cb<Integer>)` | `insertAllIgnoringConflicts` (never overwrites), `deleteTrashedThatAreInDiary` | `MonthFragment`, `DayFragment` (month Undo) |
| `getTrash()`, `countTrash(cb<Integer>)` | `TrashPreview`s, latest deleted first; `countTrashNow` | `TrashFragment`, `SettingsFragment` |
| `restoreFromTrash(ids, cb<Integer>)` | puts entries back into their month, which is created again if it is gone | `TrashFragment`, `NavHelper` and `DayFragment` (entry Undo) |
| `deleteFromTrash(ids, cb<Integer>)`, `emptyTrash(cb<Integer>)` | delete for good, then a WAL checkpoint | `TrashFragment` |
| `purgeTrash(cb<Integer>)` | deletes what is older than `TrashedEntry.KEEP_MILLIS`, then a WAL checkpoint if anything was | `Upkeep` |
| `deleteAll(cb<Void>)` (package-private in `AppViewModel`) | `deleteEverything` (all three tables, one transaction), then WAL checkpoint, `VACUUM`, checkpoint | `SettingsFragment` |
| `countFolders(cb<Integer>)`, `countEntries(cb<Integer>)` | plain `COUNT(*)`; entries = every row that is not a folder (orphans and null groups included) | `SettingsFragment` (Delete all data) |
| `countEntriesOnDay(year, month, day, cb<Integer>)` | `COUNT(*)` of day entries with that date (month 0-based), in any folder | `WritingReminderReceiver` (Skip days I wrote) |
| `saveDraft(draft)` | `upsertDraft` (`REPLACE`), after deleting other drafts of the same entry | `DayEditFragment` |
| `getDraft(entryId, key, cb<EntryDraft>)`, `clearDraft(entryId, key)` | by entry, or by key for a new entry | `DayEditFragment`; `clearDraft` also `DayFragment`, `MonthFragment` |
| `getOpenDrafts(cb<List<EntryDraft>>)` | `getDraftsNow`, only those `DraftPolicy` would offer | `MonthFragment`, `DraftsSheet`, `DayFragment`, `SettingsFragment` |
| `findWriteTarget(date, cb<WriteTarget>)` | the unsaved new entry of that day, else `getLatestEntryIdOnDayNow`, else a new one | `MonthFragment` (Write), `MainActivity` (reminder) |
| `getEntry(id)` | `WHERE id = :id` | `DayFragment`, `EntryPagesViewModel`, `DayEditFragment`, `MonthPickerSheet` |
| `getEntryPreviewsInFolder(id)` | previews ``WHERE `group` = :folderId``, date order | `DayFragment` |
| `getEntryPreviewsInMonth(year, month)` | previews by date, in any folder | `CalendarViewModel`, `CalendarDaySheet` |
| `getEntryMoodsInYear(year)` | `EntryMood` rows | `CalendarViewModel` |
| `getAllFolders()` | `getAllFolders(FOLDER_GROUP)` | `MonthPickerSheet` ("already exists" check) |
| `getFolderSummaries()` | folders + `COUNT(*)` subquery, `ORDER BY year DESC, month DESC` | `MonthFragment`, `MainActivity` (backup reminder) |
| `getRows()`, `loadRows(cb)` | `EntryRow`s of all entries, oldest first; observed or once | `SearchViewModel`, `StatsViewModel`, `LookBackSheet`; `TextExportViewModel` |
| `loadEntryIds(cb<List<UUID>>)` | ids in the same order | `EntryPagesViewModel` |
| `loadTags(cb<List<TagUse>>)` | tags of the diary from the rows, the most recently used first | `TagsSheet` |
| `statsRows()` | `EntryStat` rows, oldest first | `MonthFragment` |
| `exportEntries(sink, cb<Integer>)`, `readAllNow()` | `getAllEntriesNow()` (`ORDER BY rowid`); the callback gets the number of day entries | `BackupViewModel`; `AutoBackup` (on its own thread) |
| `importEntries(source, cb<ImportResult>)` | one transaction: entries that are in the trash are replaced by their version there, then `getAllFoldersNow`, `getAllIdsNow`, `ImportPlanner`, `insertAllIgnoringConflicts`, `deleteTrashedThatAreInDiary` | `BackupViewModel` |

`DiaryRepository.getInstance()` throws `IllegalStateException` if `init` has not run. `AppViewModel` has only a no-arg constructor (default factory). Every screen uses its own instance (`new ViewModelProvider(this)`), and `getEntry` returns a new `LiveData` per call, so screens call it once and keep the result.

`ResultCallback`, `BackupSource`, `BackupSink` and `ImportResult` are nested in `DiaryRepository`. `ImportResult` has `added` and `skipped` (day entries only) and `monthsMerged`, `monthsCreated`.

## Screens and navigation

### Activities

[AndroidManifest.xml](../app/src/main/AndroidManifest.xml) declares four activities, four activity-aliases and two receivers (`WritingReminderReceiver`, not exported; `WritingReminderRescheduler`, exported for system broadcasts). Permissions: `RECORD_AUDIO` (dictation), and for the daily writing reminder `POST_NOTIFICATIONS`, `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` (`maxSdkVersion="32"`) and `RECEIVE_BOOT_COMPLETED`. WorkManager adds `WAKE_LOCK`, `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE` and its own services and receivers to the merged manifest ([SECURITY.md section 11](SECURITY.md#11-automatic-backup-v60)). There is also a `<queries>` entry for `android.speech.RecognitionService`. There is no `INTERNET` permission. `allowBackup="false"`; [data_extraction_rules.xml](../app/src/main/res/xml/data_extraction_rules.xml) and [backup_descriptor.xml](../app/src/main/res/xml/backup_descriptor.xml) exclude every domain.

| Activity | Exported | Theme | Role |
|---|---|---|---|
| `LauncherDefault`, `LauncherNotes`, `LauncherCalculator`, `LauncherWeather` (`<activity-alias>`) | yes (`MAIN`/`LAUNCHER`) | — | Launcher entries targeting `LockScreenActivity`, each with its own label and icon. Only `LauncherDefault` is enabled in the manifest; `LauncherAliases` switches them. |
| `LockScreenActivity` | no | `Theme.DigitalDiary.Stealth` | Stealth PIN pad; starts setup on first run. |
| `ReminderTapActivity` | no | `Theme.NoDisplay` | Opens the lock screen after a tap on the writing reminder, then closes. |
| `PinSetupActivity` | no | `Theme.DigitalDiary` | First-run setup. |
| `MainActivity` | no | `Theme.DigitalDiary` | Hosts [activity_main.xml](../app/src/main/res/layout/activity_main.xml): a `CoordinatorLayout` (`main_root`) with an `AppBarLayout`/`MaterialToolbar` and the `NavHostFragment` (`R.id.nav_host_fragment`). |

`MainActivity.onCreate` applies the colour theme, sets `FLAG_SECURE`, creates the `BackupController` (it registers result launchers, so it must happen before `STARTED`), sets the Recents task description to the enabled alias, turns off the Recents screenshot on API 33+, sets `SOFT_INPUT_ADJUST_RESIZE` and calls `NavigationUI.setupActionBarWithNavController` with `monthFragment` as the only top-level destination. On the home destination, also under a sheet, the toolbar is the home header: `button_home_search`, which looks like a search field and opens Search, instead of the title, and Lock now and Settings from `menu_home.xml` (`updateHomeHeader`). Up (`onSupportNavigateUp`) is routed through the back dispatcher, so screens that intercept Back (the editor's unsaved changes) also intercept Up. `onStart` shows the lock screen when `AppLock.isLocked()`, and otherwise makes the content visible; `onStop` hides it (see [Protection hooks](#protection-hooks-launcher-aliases-lock-now-privacy-cover-backup-reminder)). `onPostResume` opens the entry a tap on the reminder asked for (see [Daily writing reminder](#daily-writing-reminder)).

### Navigation graph

[nav_graph.xml](../app/src/main/res/navigation/nav_graph.xml), start destination `monthFragment`:

```mermaid
flowchart LR
    Month["monthFragment<br/>MonthFragment (start)"]
    Sheet{{"monthPickerSheet (dialog)<br/>MonthPickerSheet<br/>folderId: UUID? = null"}}
    Day["dayFragment<br/>DayFragment<br/>folderId: UUID"]
    View["dayViewFragment<br/>DayViewFragment<br/>entryId: UUID,<br/>fromSearch: boolean = false"]
    Edit["dayEditFragment<br/>DayEditFragment<br/>entryId: UUID? = null, date: int = 0,<br/>draftKey: String? = null,<br/>restoreDraft: boolean = false"]
    Settings["settingsFragment<br/>SettingsFragment"]
    Auto["autoBackupFragment<br/>AutoBackupFragment"]
    Trash["trashFragment<br/>TrashFragment"]
    Search["searchFragment<br/>SearchFragment<br/>query: String? = null,<br/>filter: String? = null"]
    Calendar["calendarFragment<br/>CalendarFragment<br/>year: int = -1, month: int = -1"]
    Stats["statsFragment<br/>StatsFragment<br/>year: int = 0"]

    Month -- openMonthAction --> Day
    Month -- editMonthAction --> Sheet
    Month -- openSettingsAction --> Settings
    Month -- openSearchAction --> Search
    Month -- openCalendarAction --> Calendar
    Month -- openStatsAction --> Stats
    Month -- "viewEntryAction<br/>(look back)" --> View
    Month -- "addEntryAction<br/>(Write, drafts)" --> Edit
    Sheet -- "openMonthAction<br/>(popUpTo sheet, inclusive)" --> Day
    Day -- addEntryAction --> Edit
    Day -- editEntryAction --> Edit
    Day -- viewEntryAction --> View
    Day -- editMonthAction --> Sheet
    Day -- openSearchAction --> Search
    View -- editEntryAction --> Edit
    View -- searchTagAction --> Search
    Edit -- "newEntryAction<br/>(popUpTo itself, inclusive)" --> Edit
    Settings -- openAutoBackupAction --> Auto
    Settings -- openTrashAction --> Trash
    Search -- viewEntryAction --> View
    Calendar -- viewEntryAction --> View
    Calendar -- openMonthAction --> Day
    Calendar -- addEntryAction --> Edit
    Stats -- openSearchAction --> Search
    Stats -- viewEntryAction --> View
```

| Destination | Class | Safe Args arguments | Actions |
|---|---|---|---|
| `monthFragment` (start, label `@string/app_name`) | `MonthFragment` | none | `openMonthAction` → `dayFragment`; `editMonthAction` → `monthPickerSheet`; `openSettingsAction` → `settingsFragment`; `openSearchAction` → `searchFragment`; `openCalendarAction` → `calendarFragment`; `openStatsAction` → `statsFragment`; `viewEntryAction` → `dayViewFragment`; `addEntryAction` → `dayEditFragment` |
| `monthPickerSheet` (`<dialog>`) | `MonthPickerSheet` | `folderId: UUID`, nullable, default `null` (null = create) | `openMonthAction` → `dayFragment`, `popUpTo` the sheet inclusive (closes the sheet) |
| `dayFragment` | `DayFragment` | `folderId: UUID` | `addEntryAction`, `editEntryAction` → `dayEditFragment`; `viewEntryAction` → `dayViewFragment`; `editMonthAction` → `monthPickerSheet`; `openSearchAction` → `searchFragment` (`filter` = the month) |
| `dayViewFragment` | `DayViewFragment` | `entryId: UUID`; `fromSearch: boolean`, default `false` (swipe through the entries found instead of the whole diary) | `editEntryAction` → `dayEditFragment`; `searchTagAction` → `searchFragment` (`filter` = the tag) |
| `dayEditFragment` | `DayEditFragment` | `entryId: UUID`, nullable, default `null` (null = new entry); `date: int`, default `0` (new entry only: its date as `Days.number`; 0 = today); `draftKey: String`, nullable, default `null` (the unsaved new entry to continue); `restoreDraft: boolean`, default `false` (restore a draft without asking) | `newEntryAction` → `dayEditFragment`, `popUpTo` itself inclusive |
| `settingsFragment` (label `@string/title_settings`) | `SettingsFragment` | none | `openAutoBackupAction` → `autoBackupFragment`; `openTrashAction` → `trashFragment` |
| `autoBackupFragment` (label `@string/title_auto_backup`) | `AutoBackupFragment` | none | none |
| `trashFragment` (label `@string/title_trash`) | `TrashFragment` | none | none |
| `searchFragment` (label `@string/title_search`) | `SearchFragment` | `query: String`, nullable, default `null` (initial search text); `filter: String`, nullable, default `null` (initial filter, `SearchFilter.encode`) | `viewEntryAction` → `dayViewFragment` |
| `calendarFragment` (label `@string/title_calendar`) | `CalendarFragment` | `year`, `month: int`, default `-1` (= current month; month 0-based) | `viewEntryAction` → `dayViewFragment`; `openMonthAction` → `dayFragment`; `addEntryAction` → `dayEditFragment` |
| `statsFragment` (label `@string/title_stats`) | `StatsFragment` | `year: int`, default `0` (= the period kind chosen last) | `openSearchAction` → `searchFragment`; `viewEntryAction` → `dayViewFragment` (around the longest silence) |

Fragment-to-fragment actions use `nav_enter` / `nav_exit` / `nav_pop_enter` / `nav_pop_exit`; the sheet actions have no animation. Destination labels become toolbar titles; `dayFragment` (the month) and `dayEditFragment` ("New entry" / "Edit entry") set their titles in code with `NavHelper.setTitle`. Sheets that are not destinations (`CalendarDaySheet`, `LookBackSheet`, `DraftsSheet`, `StatsSilenceSheet`) navigate with their screen's actions through their parent fragment.

The Safe Args plugin generates `*Args` and `*Directions` classes at build time (for example `MonthFragmentDirections.openMonthAction(folderId)`, `DayFragmentArgs.fromBundle(...).getFolderId()`). Optional arguments are set on the action object (`action.setFolderId(...)`, `action.setEntryId(...)`, `action.setDate(...)`). Renaming an ID, action or argument renames these methods; rebuild after editing the graph. A fragment's `SavedStateHandle` is pre-filled with its nav arguments, so a ViewModel must not keep its own state under an argument's name (see [Known quirks](#known-quirks)).

### `NavHelper`

- `navigate(fragment, directions)` navigates only if the current destination has that action, so double taps or taps while a sheet is opening are ignored. All screens navigate through it.
- `postMessage(fragment, message)` puts a message in the previous back-stack entry's `SavedStateHandle`; `showMessages(fragment, view)`, called in `onViewCreated`, shows it as a Snackbar. Used for "Entry added" and "Entry updated".
- `showEntryDeleted(screens, viewModel, entryId)` shows "Entry deleted" with Undo (`restoreFromTrash`) on the screen that is visible after the reading screen or editor has closed.
- `snackbar(...)` builds a Snackbar that is dismissed when the fragment's view is destroyed.
- `setTitle(fragment, title)` sets the support action bar title.

Going back is `NavHostFragment.findNavController(this).popBackStack()`; deleting from the editor also closes the deleted entry's reading screen if the editor was opened from there.

### Dialogs and sheets outside the graph

| Shown by | What | How |
|---|---|---|
| `MonthFragment`, `DraftsSheet`, `DayFragment`, `DayViewFragment`, `DayEditFragment`, `TrashFragment`, `SettingsFragment` | Delete month or entry / unsaved changes / restore or discard a draft / entry gone / restore or delete from the trash / change app icon | `ConfirmDialogFragment` in the child fragment manager; result through the Fragment Result API (survives rotation) |
| `SettingsFragment` | Final "Delete all data?" with Export first | `DeleteAllDialogFragment` |
| `DayEditFragment` | Dictation permission rationale and "Open settings" | `Dialogs.show(Dialogs.builder(...))`: plain `AlertDialog`s, not restored after rotation |
| `MonthFragment`, `DayFragment` | Row menus (`menu_year`, `menu_month_row`, `menu_entry_row`) | `PopupMenu` |
| `MonthFragment` | Drafts; look back | `DraftsSheet`, `LookBackSheet` (`SecureBottomSheet`), child fragment manager |
| `DayEditFragment` | Tags | `TagsSheet` (`SecureBottomSheet`), child fragment manager |
| `MonthFragment` (Write for another day), `DayEditFragment`, `SearchFragment` and `StatsFragment` (own dates) | Date picker | `MaterialDatePicker` in the child fragment manager, its window marked secure when its view is created, its listener attached again after rotation |
| `SearchFragment` | Filter sheets | `SearchDatesSheet`, `SearchTagsSheet`, `SearchMoodsSheet` (`SecureBottomSheet`), child fragment manager |
| `CalendarFragment` | Day sheet; month/year picker | `CalendarDaySheet` (`SecureBottomSheet`), `MonthYearPickerDialog` (`SecureDialogFragment`), child fragment manager |
| `StatsFragment` | Cards; all tags or hidden words; longest silence | `StatsCardsSheet`, `StatsListSheet`, `StatsSilenceSheet` (`SecureBottomSheet`), child fragment manager |
| `TextExport.start`, `startMonth` | Save as PDF or text | `TextExportSheet`, Activity fragment manager (it outlives the screen) |
| `SettingsFragment`, `AutoBackupFragment` | Theme, App icon, Backup reminder; how often to back up | `SecureListPreferenceDialog` |
| `AutoBackupFragment` | Password of the automatic backup | `BackupPasswordSheet.newAutomatic` |
| `PinFlows` | `PinSheet`, `SecurityQuestionSheet` (EDIT) | Activity fragment manager; result via Fragment Result API (`PinFlows.RESULT_OK`) |
| `LockScreenActivity` | `SecurityQuestionSheet` (RECOVER) | Hold-to-recover on the pad |
| `BackupController` | `BackupPasswordSheet`, `BackupConfirmDialog`, `BackupProgressDialog` | Driven by `BackupViewModel.getState()` |

`ConfirmDialogFragment.builder(requestKey).title(...).message(...).positiveButton(...).destructive(true).payload(bundle).show(getChildFragmentManager(), tag)`; listen with `setFragmentResultListener(requestKey, ...)` on the same fragment manager and read `isConfirmed(result)` and `payload(result)`. Negative, Back and outside taps deliver "not confirmed". `neutralButton(...)` adds a third answer, read with `isNeutral(result)` (the editor's Discard beside Save and Keep editing). For a dialog that Back must not dismiss, call `build()`, then `setCancelable(false)` and `show` yourself (the editor's restore-draft and entry-gone dialogs do this, so a draft is never thrown away by accident). The payload carries what the answer needs (a folder id, a title), because the fragment that asked may have been recreated.

Toolbar menus are added with `MenuProvider` tied to the view lifecycle: `menu_home` (Lock now, Settings; added by `MainActivity`, home only), `menu_day` (all in the overflow: Filter this month, Save as PDF or text, Change month, Delete month), `menu_day_view` (Favourite, Edit, Delete), `menu_day_edit` (Favourite, Save; overflow: New entry for today, Delete), `menu_search` (Save as PDF or text, while something is found), `menu_stats` (Choose cards), `menu_trash` (Restore all, Empty trash).

### What each screen does

- **`MonthFragment`**: one list (`HomeAdapter`) of `HomeRow`s, built from `getFolderSummaries()`, `statsRows()` (`HomeSummary`) and `getOpenDrafts`:
  - The Calendar and Statistics cards, with the days written this month and the current streak.
  - A line for unsaved entries: one opens in the editor, several open `DraftsSheet`; long press discards a single one.
  - The look back line, which opens `LookBackSheet` (see [Discover](#discover-search-calendar-look-back-and-statistics)).
  - The years, newest first, with their months (`item_month.xml`). Only the latest year is open at first; a tap opens or closes a year, which `HomePrefs` remembers. The year menu has Save as PDF or text and Statistics; the + on the latest year is New month (`editMonthAction()`).
  - Month tap → `openMonthAction`; ⋮ or long press → Filter this month, Save as PDF or text, Change month, Delete month (`ConfirmDialogFragment`, `deleteFolderForUndo`, Undo calls `restore`).
  - `fab_write` → `findWriteTarget(today)` → `addEntryAction`; long press picks another day first. `shrinkFabOnScroll` collapses the button while scrolling down (shared with `DayFragment`).
  - An empty diary shows "write the first entry" and "import a backup" instead.
- **`MonthPickerSheet`**: year field with ‹ › (1-9999) and a 4×3 grid of checkable month buttons (`item_month_button.xml`). Observes `getAllFolders()` to detect a month that already exists: in create mode the button turns into "Open" and opens it; in change mode Save is disabled. Create inserts a `new DiaryEntry()` and navigates with `openMonthAction`; Save updates the folder (its entries keep their dates) and dismisses. Create/Save is disabled from the first tap until the write's callback, and re-enabled with an error if it fails. Selection survives rotation (instance state). Window secured in `onStart`.
- **`DayFragment`**: observes the folder row (title, empty-state text) and `getEntryPreviewsInFolder`, sorted with `EntryDateComparator.PREVIEWS`. The current month opens at its latest entry (`placeList`). Cards (`item_entry.xml`) show day, weekday, Title or "Untitled", mood, star, preview, and the full date when the entry is outside the month. Tap → `viewEntryAction`; FAB / "Write first entry" → `addEntryAction` (`date` from `DateLabels.defaultEntryDate`); long press → Edit (`editEntryAction`) / Delete; swipe left or right (`ItemTouchHelper`) → delete with Undo (`restoreFromTrash`). Edit and Delete are also accessibility actions. A draft card (`card_draft`) offers Continue / Discard for an unsaved entry of this month (see [Writing](#writing-editor-drafts-tags-and-reading-screen)). Toolbar: Filter this month (`openSearchAction`), Save as PDF or text, Change month, Delete month (confirm, `deleteFolderForUndo`, pop, Undo Snackbar).
- **`DayViewFragment`**, **`DayEditFragment`**: see [Writing](#writing-editor-drafts-tags-and-reading-screen).
- **`SearchFragment`, `CalendarFragment`, `StatsFragment`**: see [Discover](#discover-search-calendar-look-back-and-statistics).
- **`TrashFragment`, `AutoBackupFragment`**: see [Automatic backup, trash and text export](#automatic-backup-trash-and-text-export).
- **`SettingsFragment`**: Security (Change PIN / security question → `PinFlows`; Lock now → `MainActivity.lockNow`; Private keyboard switch), Privacy (App icon → confirmation, then `LauncherAliases.apply`), Reminders (daily writing reminder, see [Daily writing reminder](#daily-writing-reminder)), Backup (Export / Import → `BackupFlows`, Export's summary shows the last backup; Backup reminder list), Data (Automatic backup, Trash, Delete all data), Appearance (Theme → `ThemePrefs.apply`, AppCompat recreates the activities; Colour theme → `ColourThemeSheet`), About (`BuildConfig.VERSION_NAME`). **Delete all data** counts months, entries, trashed entries and open drafts (`countFolders`, `countEntries`, `countTrash`, `getOpenDrafts`): if all are 0 it says the diary is already empty; otherwise `PinFlows.requirePin(..., REQUEST_DELETE_ALL, ...)`, then it counts again and shows `DeleteAllDialogFragment` with the numbers, an "Export first" button and, if there are automatic backups, that these files stay. Then it calls `HomePrefs.clear`, `StatsPrefs.clearHiddenWords` and `deleteAll`, and says how that ended (a toast for a failure). A failed count shows `delete_all_count_failed`. The Delete-all title is set in code (red), which is why it has no `android:title` in [settings.xml](../app/src/main/res/xml/settings.xml).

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
- **`AppLock.requestWrite(date)`** remembers that a tap on the reminder asked for the entry of a day. It holds only the date. `writeRequest()` returns 0 while the app is locked; the request is dropped when the app goes to the background and by `lockNow`.
- **Relock mode** is used when `EXTRA_RELOCK` is set (`LockScreenActivity.newRelockIntent`, from `MainActivity.onStart`) or when the lock screen is not the task root (a launcher alias tapped while the diary task is alive). In relock mode Back calls `moveTaskToBack(true)` instead of uncovering the diary, and so does a lockout (bug B1: before v5.0 it called `finishAffinity()`, which destroyed `MainActivity` and the entry being written; the lockout is persisted, so the wait still applies when the user returns). In launch mode (cold start, nothing underneath) a lockout still closes the task.
- The stealth pad turns off the default focus highlight (API 26+), which otherwise drew a grey overlay on the black screen after a key event. On API 31+ `values-v31/themes.xml` makes the system splash of `Theme.DigitalDiary.Stealth` black with no icon.
- **`AppLock.launchExternal(runnable)`** sets a one-shot skip so returning from a system file picker does not ask for the PIN; it is ignored if the user was away longer than `SKIP_LOCK_MAX_AWAY_MS` (2 minutes). `AppLock.isLocked()` applies that limit itself, because on API 29+ the process "foreground" event can arrive after `MainActivity.onStart()` has already asked whether to lock. Every picker callback calls `cancelSkipNextLock()` first. Use the same pattern for any new trip to another app.
- **`PinPadView`** has three modes: `MODE_STEALTH` (lock screen, draws nothing; zones in `STEALTH_ZONES`), `MODE_PRACTICE` (outlined zones on black: setup practice and the welcome/done diagrams) and `MODE_VISIBLE` (normal keypad in sheets and setup). Holding the check key for `HOLD_TO_RECOVER_MS` (2000 ms) calls `Listener.onCheckHeld()`.
- **`PinManager`** (`PinManager.get(context)`) is the only class that reads or writes `security_prefs`. Hashing methods are `@WorkerThread`; screens run them through `SecureTaskViewModel` on `SecurityExecutor`.
- **Secrets** are `char[]` in ViewModels (`PinBuffer`), wiped after use, never in a `Bundle`, `Intent` or log. After process death security screens restart at their first step.
- **`PinFlows.requirePin`** is how other features ask for the PIN (Delete all data, and turning off or changing the password of the automatic backup). Wrong PINs there count towards the same lockout.
- Details of Lock now, the privacy cover and the disguised icon: [SECURITY.md section 8](SECURITY.md#8-protect-features-v50).

## Backup export and import

Format, key derivation, limits and error reasons are specified in [SECURITY.md section 5](SECURITY.md#5-encrypted-backup-format-ddbackup-version-1). The payload is the CSV produced by `DiaryBackup`, gzip-compressed by `BackupFiles` and sealed by `BackupCrypto`.

**Payload (header v3, since v6.0):**

```
"day","month","year","id","group","desc","text","created_at","updated_at","favorite","mood","tags"
```

Every field is quoted, quotes are doubled, lines end with `\n`. `favorite` is `0`/`1`, `mood` empty or `1`-`5`, timestamps integers >= 0, `tags` as in the database. The v5 header (`HEADER_V2`, without `tags`), the v2.0-v4.0 header (`HEADER_V1`, the first seven columns) and legacy `==>>` files are still read, with defaults for the new columns; the header decides how many fields each row must have. Drafts and the trash are not backed up. v5.1 and older can't read a v6.0 backup. `DiaryBackup` has its own RFC 4180 writer and parser (`writeRecord`, `parseCsv`; opencsv was removed in v5.0): reading accepts quoted and unquoted fields and `\n`, `\r\n` or `\r` line ends (kept as `\n` inside quotes), and rejects an unterminated quote or text after a closing quote. An empty `group` in a row is repaired with a fresh random folder id that matches nothing, so the import treats the entry as an orphan (below) instead of crashing.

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
    R->>R: getAllEntriesNow (ORDER BY rowid), BackupWriter.writeAndVerify:<br/>encrypt, write, read back, verify (delete on failure)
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
- **Import planning.** `DiaryRepository.importEntries`, in one transaction, reads the existing month folders and ids and asks `ImportPlanner` (pure Java) which rows to insert. A row whose id already exists is never written. Every incoming month folder is mapped to a final folder: itself, an existing folder for the same month/year (if the database already has several, the one with the smallest id text), or an earlier folder for that month in the same file. Each new entry is pointed at its folder's final folder. An entry whose folder is neither in the file nor in the database (or whose `group` is not a folder) goes into the folder of its own month/year, created if needed with `created_at`/`updated_at` = now. Rows are inserted in file order, folders first, with `OnConflictStrategy.IGNORE`; existing rows are never changed. An imported entry leaves the trash. `ImportResult` counts day entries (`added`, `skipped`) and months (`monthsMerged`, `monthsCreated`). A month counts as merged only if at least one added entry lands in it, so re-importing the same backup reports no merge.
- No storage permission is needed; the pickers grant access to one document. `BackupController.suggestedFileName` gives `DigitalDiary-yyyy-MM-dd.ddbackup`.

## Automatic backup, trash and text export

What is stored where, and what that means, is in [SECURITY.md sections 9, 11 and 12](SECURITY.md#9-data-on-the-device-v50).

**Automatic backup** (Settings > Automatic backup, off by default, Android 6+: `AutoBackup.isSupported`).

- **Turning it on.** `AutoBackupFragment` asks for a folder (`OpenDocumentTree` under `AppLock.launchExternal`), then for a password (`BackupPasswordSheet.newAutomatic`). `AutoBackup.turnOn` stores both and makes the first backup. Turning it off and changing the password ask for the PIN first (`PinFlows.requirePin`). Turning it off deletes the stored password and its key and gives the folder permission back; the files stay.
- **State.** The settings are in a private preferences file, `auto_backup`. `AutoBackup.getState()` is a `LiveData` with the last success, the number of files and the last `Problem` (`FOLDER_LOST`, `PASSWORD_LOST`, `STORAGE_FULL`, `CHECK_FAILED`, `FAILED`).
- **When it runs.** `Upkeep` watches the activities and, on the first screen of a new day, purges the trash and calls `runIfDue`; this needs no PIN. While the automatic backup is on, a periodic WorkManager job (`UpkeepWorker`, every 6 hours, no network) does the same with the app closed. `BackupFrequency.isDue` compares calendar days (daily, weekly by default, monthly), so a late run does not shift the next one.
- **What it writes.** `DigitalDiary-auto-yyyy-MM-dd-HHmmss.ddbackup`, the same format as an export, written and checked by `BackupWriter`. A diary without entries is not backed up, so an emptied diary can't push out good backups. A success also sets `PrivacyPrefs.setLastBackupAt`.
- **Cleaning up.** `OwnBackups` keeps the newest 5 files. It deletes only files that it remembers creating and whose name and size are unchanged. It never lists the folder.
- **Failures.** Nothing is shown in the background. `AutoBackupNotice` shows the problem on the home screen once after each unlock, with a Show button. While the automatic backup is on, it takes the place of the backup reminder.

**Trash.** `delete` and `deleteFolderForUndo` move entries to `trash_table`; Undo takes them out again. `TrashFragment` lists `getTrash()` with the days left; a tap offers Restore and Delete for good, the menu Restore all and Empty trash. `purgeTrash` deletes entries after 30 days, when `Upkeep` runs.

**Save as PDF or text.** `TextExport.start(fragment, filter, query)` is called from the year menu, Search and Settings, `startMonth(fragment, folder)` from the month menu and the month screen. A month is first chosen by its folder (`SearchFilter.withFolder`), so entries dated outside it are included; once a date or a shortcut is used, only dates count (`ExportPeriod`). A range up to the last day of a month ends on day 31 (`Days.monthEnd`), so that impossible dates of old versions (31 February) are not lost.

`TextExportSheet` has the dates, the number of entries, the format, the cover switch and the warning that the file is not encrypted, then opens `CreateDocument` under `AppLock.launchExternal`. `TextExportViewModel` finds the entries (`ExportText.select`, the same rules as Search, oldest first) and writes them on its own thread, only while the app is unlocked; a file that fails is deleted. `ExportPdf` runs twice over the entries, first only measuring: that gives the total for "Page 2 of 9" and the page of each month for the contents. It lays out one paragraph at a time on A4 pages with `PdfDocument`, so long entries are never cut. A month begins on a new page, and so does an entry that has no room on the rest of a page (`fits`).

## Writing: editor, drafts, tags and reading screen

**Editor state.** `DayEditFragment` keeps the form (date, tags, mood, star, loaded flag, initial values, length limits, current prompt, draft key) in instance fields saved in the instance state, plus a fragment-scoped `EditorState` ViewModel for what must survive a rotation while a write is in flight: `saving` and the one-shot save outcome (`SAVED_NEW`, `SAVED_UPDATE`, `ENTRY_GONE`, `FAILED`). Repository callbacks capture only that ViewModel and `AppViewModel`, never the fragment, so a result that arrives during a rotation is handled by the new view. The editor closes only on success. A failure shows "Couldn't save. Your text is kept as a draft." with Retry. If the entry is gone, a dialog offers Save as new. A new entry with no Title, text, tag, mood or star is discarded instead of saved. Back and Up with unsaved changes offer Save, Discard and Keep editing.

**Which month.** A new entry has the date of the `date` argument (0 = today). The editor never needs a month to exist: `saveNewEntry` files the entry under the month of its date and creates that month if needed. `saveChangedEntry` moves an entry when its year or month was changed.

**Write.** `fab_write`, a day in the calendar or the reminder lead to one editor per day where possible: `findWriteTarget(date)` gives a `WriteTarget`, whose `editorArgs()` open the unsaved new entry of that day, else the day's latest entry, else an empty one. "New entry for today" in the editor of an existing entry saves it and opens an empty entry (`newEntryAction`).

**Drafts.** Autosave runs 1.5 s after any change and in `onStop`. It writes an `EntryDraft` only while the form differs from what was loaded, and clears it otherwise; not while a save is running. It starts only after the stored draft has been dealt with (`mDraftChecked`), so a fresh form never overwrites an older draft before the user chooses. `DraftPolicy` (pure) decides what is offered: any content for a new entry; for an existing entry only a draft saved after the entry's `updated_at` that differs from it. The restore dialog is a non-cancelable `ConfirmDialogFragment` (Restore / Discard); with `restoreDraft` the editor restores without asking. The home screen and `DayFragment` list unsaved entries from `getOpenDrafts`. Save success, Discard and delete clear the draft; the repository's single-thread executor keeps the order of these writes.

**Limits and keyboard.** Title and body have `InputFilter.LengthFilter`s of `DayEditFragment.MAX_TITLE_LENGTH` / `MAX_TEXT_LENGTH`, aliases of `DiaryEntry.MAX_TITLE_LENGTH` (500) / `MAX_TEXT_LENGTH` (200,000), widened to the stored length for an older, longer entry so nothing is cut. A "characters left" hint appears near the limit. Unless turned off (`PrivacyPrefs.isKeyboardLearningOff`, default on), both fields get `IME_FLAG_NO_PERSONALIZED_LEARNING`; the v4 `privateImeOptions` that hide Gboard's mic key stay.

**Tags.** An entry's tags are the added ones (`tags` column) and the `#words` of its Title and text; `Tags.of` joins them, each once. `Tags.key` compares them without case and with one Unicode form, so "Travel" equals "#travel", but "café" is not "cafe". `TagsSheet` adds and removes tags and suggests those of the diary (`loadTags`); it never changes the text. `HashtagParser` finds `#tag` at a word start (letters, digits, marks, `_`, any script, at least one letter, at most 50 chars).

**Words and prompts.** `WordCount` counts runs of letters, digits and combining marks (joined by `' ’ - _`, and `. , :` between digits), and CJK/kana one per character; reading time is words / 200, rounded up. The editor shows the count (updated 250 ms after typing stops). The prompt chip (`view_editor_fields.xml`) appears on an empty entry and picks from `writing_prompts` (42 prompts in `strings_writing.xml`); Use puts the prompt in the Title (or at the top of the text).

**Mood and favourite.** `MoodPicker` is a row of five faces (`ic_mood_1`..`ic_mood_5`, names `mood_1`..`mood_5`: Awful, Bad, Okay, Good, Great) with single choice, tap-again-to-clear and state descriptions for TalkBack. The same names are used everywhere. The star is a toolbar toggle in the editor (part of the form) and on the reading screen (`setFavorite` at once).

**Reading screen.** `DayViewFragment` is a `ViewPager2` with one page per entry, oldest first. The pages are the whole diary or, opened from Search (`fromSearch`), the entries found, which `FoundEntries` hands over in Search's back stack entry. `EntryPagesViewModel` reads only the ids of the diary (`loadEntryIds`) and loads whole entries for the page shown and its neighbours; the entry shown and the ids found are saved state. The order is read again whenever the view is created. If the entry shown is gone, its nearest neighbour takes its place (`EntryPages`). A page shows the full date, selectable Title and text, a meta line ("Good · 312 words · 2 min read") and the tags as small, quiet chips; a tap on a tag opens Search with it (`searchTagAction`), in place of an earlier tag search. The bar below has the dates of the entries before and after. While text is selected, swiping is off. Delete → confirm, `delete`, pop, `NavHelper.showEntryDeleted`.

**Month delete with Undo** (month screen): `deleteFolderForUndo` returns the deleted rows; the screen pops back and the Undo Snackbar is shown on the NavHostFragment's container (the month screen is gone by then), anchored to the FAB of the screen below and dismissed on the next navigation. Undo calls `restore`.

## Discover: search, calendar, look back and statistics

`SearchFragment`, `CalendarFragment` and `StatsFragment` keep their UI state in `SavedStateHandle` view models that call `DiaryRepository` directly. Search, statistics and look back observe `getRows()`, so the whole diary is in memory while they are open; the calendar reads previews and moods. All logic worth testing is in pure classes with JVM tests.

- **Search.** The field searches 250 ms after the last keystroke (at once with the keyboard's search key). `SearchViewModel` keeps query and `SearchFilter` under `search_*` keys and runs `EntrySearch.find` on its own thread; `LatestJob` drops results that a newer search has overtaken. `TextFold` ignores case and Latin, Greek and Cyrillic accents. Results are latest first; without query and filter the latest 20 entries are shown. The arguments `query` and `filter` set the first search. Cards show a `SearchSnippet`: the first match in the whole text, starting a few words before it with "…" when it is far in, highlighted in bold on `colorPrimaryContainer`. The field honours the private keyboard setting.
- **Filters.** `SearchFilter` is immutable: favourites, moods (also none), dates, tags (`TagMode` ANY, ALL or NONE), and a weekday or whole word that only Statistics sets. All of them apply together. `encode` and `decode` turn it into text for nav arguments and saved state. `SearchChips` decides order and label of the chips; Dates, Tags and Mood open a sheet whose choice applies at once.
- **Calendar.** `CalendarGrid` computes the blank cells, the rows (4-6) and the column order for any month and first day of the week, plus `epochDay`, `dayOfWeek`, `daysInMonth` (proleptic Gregorian). A day is a circle in the colour of its mood (`YearMoods`: that of the day's latest entry with one; `MoodColours`), or an outline if its entries have none; today has a ring. ‹ ›, a swipe (`SwipeLayout`) and Today change the month; the title opens `MonthYearPickerDialog`. A day with one entry opens it; other days, and any long press, open `CalendarDaySheet`, whose button writes an entry for that day (`addEntryAction` with `date`). The year view (`YearMoodsView`) draws twelve small months, three, four or six across depending on the width, with a dot per day; a tap opens that month, and screen readers get one node per month with its days written and usual mood. Colour is never the only sign: both views have the legend, and the month, the day list and the spoken labels name the mood. Month or year and the page shown are saved state (`calendar_*` keys).
- **Look back.** `LookBack` finds entries of the same day and of the same week (three days either side) in earlier years; 29 February counts as 28 February. The home line shows the counts, `LookBackSheet` the entries, newest first, and a random entry that is not one of the last ten shown (`HomePrefs`, ids only).
- **Statistics.** `StatsPeriod` is a week, month, year, the whole diary or own dates, never past today; ‹ › step through the first three. `StatsViewModel` computes `DiaryStats` on its own thread whenever the rows, the period or the hidden words change. The cards (`StatsLayout.Card`): totals (entries, words, favourites, streaks, longest silence), year by year, entry length, moods, weekdays, words and tags. `StatsCards` fills them; nearly everything opens Search with the period and that item as filter. `StatsCardsSheet` hides and orders the cards.
  - Impossible dates count in the totals but not where a real day is needed; entries dated after today don't count yet.
  - Words: `PeriodWords` takes words that are in at least 3 entries of the period and at least twice as common there as in the rest of the diary; for the whole diary, the most used words. `CommonWords` (English, Hindi) and hidden words are left out.
  - `StatsPrefs` stores the kind of period, own dates, the cards and the hidden words (`stats_*` keys, default `SharedPreferences`).
- **Dates.** `Days.number` is the form in which dates are compared and passed on. `DateLabels` formats every date in the UI and stays pure Java. Combined labels (`fullDate`, `mediumDate`, `shortDate`, `monthYear`, `dayMonth`, `weekdayDayMonth`) ask a `PatternSource` for the locale's pattern for a skeleton. On ART (`java.vm.name` = "Dalvik") the source is `AndroidDatePatterns` (cached `DateFormat.getBestDateTimePattern`); on the JVM it is `FIXED`, the British-style patterns the app used before, so JVM tests need no Android classes. A pattern that fails to format falls back to `FIXED`. Results: en-US "Sunday, December 20, 2026", en-GB "Sunday 20 December 2026", de-DE "Sonntag, 20. Dezember 2026".

## Protection hooks: launcher aliases, Lock now, privacy cover, backup reminder

The security side is specified in [SECURITY.md section 8](SECURITY.md#8-protect-features-v50); this is where it lives in the code.

- **Launcher aliases.** `LockScreenActivity` has no launcher intent filter and is not exported. The manifest declares four `<activity-alias>` entries targeting it (`LauncherDefault` enabled; `LauncherNotes`, `LauncherCalculator`, `LauncherWeather` disabled), with icons in `mipmap*/ic_launcher_{notes,calculator,weather}` and `drawable/ic_launcher_*_foreground`. `LauncherAliases` (enum `Option` mirrors the manifest; `LauncherAliasesTest` checks that) enables the chosen alias first and then disables the others with `setComponentEnabledSetting(..., DONT_KILL_APP)`, so there is never no launcher entry. The component state is the source of truth; `PrivacyPrefs.launcher_alias` mirrors it. `applyTaskDescription` sets the Recents label and icon to the enabled alias (called by `LockScreenActivity` and `MainActivity`). Launching through any alias on top of a running task still opens the lock screen in relock mode (`!isTaskRoot()`).
- **Privacy cover.** `MainActivity` makes `main_root` invisible in `onStop` (except for a configuration change) and whenever `onStart` finds the app locked; only an unlocked `onStart` shows it again. On API 33+ it calls `setRecentsScreenshotEnabled(false)`.
- **Lock now.** The lock icon in `menu_home.xml` (home only) and Settings > Lock now call `MainActivity.lockNow()`: `AppLock.lockNow()`, hide the content, start the lock screen in relock mode.
- **Backup reminder.** On the home destination `MainActivity` shows a Snackbar with an Export action (through `NavHelper.snackbar` on the home fragment's view) when the diary has entries (counted from `getFolderSummaries()`) and `PrivacyPrefs.shouldShowBackupReminder` says so; not while the automatic backup is on, which has its own message (`AutoBackupNotice`), nor while a tap on the writing reminder is being served. The rule is pure and JVM-tested: never when the reminder is off, at most once a day (`backup_reminder_shown_at`), and a diary that was never backed up is measured from the first check (`backup_reminder_anchor_at`). `BackupViewModel` and `AutoBackup` set `last_backup_at` after a verified backup; Settings shows it in the Export summary.
- **`PrivacyPrefs`** (default `SharedPreferences`, `PrivacyPrefs.get(context)`): `keyboard_learning_off` (boolean, default true), `last_backup_at` (long, 0 = never), `backup_reminder_days` (int stored as String, default 30, 0 = off), `launcher_alias` (String, default `"default"`), plus the two reminder bookkeeping keys above.

## Daily writing reminder

The privacy side is in [SECURITY.md section 10](SECURITY.md#10-daily-writing-reminder-v51).

- **Settings.** Settings > Reminders: a `SwitchPreferenceCompat` for `writing_reminder_enabled` (default off), "Reminder time" (`writing_reminder_minute_of_day`, an `int` of minutes after midnight, default 21:00, stored by `SettingsFragment` because no preference edits it) and "Skip days I wrote" (`writing_reminder_skip_if_written`, default on); the other two depend on the switch. The keys live in `WritingReminder` and `strings_reminder.xml`.
- **Switching on.** On Android 13+ without `POST_NOTIFICATIONS`, the change listener returns `false` and asks for the permission under `AppLock.launchExternal`; a grant turns the switch on. A denial, or notifications blocked by the user, shows a Snackbar whose Settings button opens the app's notification settings (also under `launchExternal`); if notifications are allowed when the user comes back, the switch turns on by itself. The summary says "Every day at …", or that notifications are off, plus the real-name caveat when a disguised icon is chosen. It is refreshed in `onResume`.
- **Time picker.** A `MaterialTimePicker` (12- or 24-hour from `DateFormat.is24HourFormat`), tag `reminderTimePicker`. It keeps no listener across rotation, so `onViewCreated` re-attaches the OK listener and the `FLAG_SECURE` observer to a restored picker.
- **Alarm.** `WritingReminder.schedule` computes `nextTriggerAt(now, minuteOfDay, zone)`: today's wall-clock time if still ahead, else tomorrow's, the time re-set after adding a day so a DST change keeps the wall-clock time (a time skipped by clocks going forward falls just after the jump). It uses `setExactAndAllowWhileIdle` when `canScheduleExactAlarms()` (always true before Android 12), else `setAndAllowWhileIdle`, whose window for an alarm a day away can be an hour. One `PendingIntent` (request code 1, `FLAG_IMMUTABLE`), so scheduling replaces the previous alarm.
- **Firing.** `WritingReminderReceiver` checks the switch, re-arms the next day first, then counts today's entries on the repository executor (`goAsync`) and calls `WritingReminder.show` when there are none (or on a query error). `show` checks `canNotify` (permission, app notifications, channel not blocked), creates the `writing_reminder` channel (default importance) and posts notification 1001: fixed title and text, `ic_notification_write`, `CATEGORY_REMINDER`, `VISIBILITY_PUBLIC`, auto-cancel.
- **Opening today's entry.** The content intent (request code 2, `FLAG_IMMUTABLE`) starts `ReminderTapActivity`, which shows nothing and has a task of its own. If the diary has a task with open screens, it starts `LockScreenActivity` with `EXTRA_WRITE_TODAY` on top of that task (`AppTask.startActivity`); otherwise it starts it in a new task with the launcher's action and category, so that the app icon finds that task later. One intent for both cases does not work: Android then only brings the app to the front and drops the extra, or the app icon adds a second lock screen. The lock screen calls `AppLock.requestWrite(Days.today())` (not for a launch from Recents). If the diary is open and unlocked it goes straight on; otherwise after the PIN. `MainActivity.openRequestedEntry` then closes an open editor (its text stays as a draft), calls `findWriteTarget` and opens the editor on top of the current screen.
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
- Code and layouts use theme attributes (`?attr/colorPrimary`, `MaterialColors.getColor(...)`) rather than `@color/md_theme_*` directly. Custom views read `colorPrimary`, `colorPrimaryContainer` and friends at run time. The one exception is the five mood colours of the calendar and the PDF, which are the same in every theme (`mood_1` to `mood_5` in `colors_calendar.xml`, used through `MoodColours`).
- **App icon** (v6.0): the vectors `ic_launcher_foreground.xml` and `ic_launcher_monochrome.xml` (Android 13+ themed icons).
- `targetSdk` is 34, so the app does not have to handle API 35's forced edge-to-edge layout (bottom sheets opt in to edge-to-edge themselves).

## Resource naming conventions

| Kind | Pattern | Examples |
|---|---|---|
| Layouts | `activity_*`, `fragment_*` (screens), `item_*` (list rows, repeated buttons), `sheet_*` (bottom sheets), `dialog_*`, `view_*` (reusable views) | `fragment_day_edit`, `item_month`, `sheet_month_picker`, `dialog_backup_progress`, `view_pin_pad_entry` |
| View IDs (UI screens) | `<widget>_<what>`: `list_`, `text_`, `edit_`, `button_`, `fab_`, `grid_`, `empty_` | `list_results`, `text_entry_title`, `edit_year`, `fab_new_entry`, `empty_entries` |
| View IDs (security layouts) | short per-layout prefix | `bp_*` (backup password sheet), `sq_*` (security question sheet), `pin_entry_*`, `pin_sheet_*`, `setup_*`, `question_*`, `practice_*` |
| Menus | `menu_<screen>`, `menu_<thing>_row` for popups | `menu_day_view`, `menu_month_row` |
| Menu item IDs | `action_*` | `action_save_entry`, `action_delete_month` |
| Navigation | camelCase: destinations `<screen>Fragment` / `<name>Sheet`, actions `<verb><Thing>Action`, args `folderId` / `entryId` | `dayEditFragment`, `openMonthAction` |
| Drawables | `ic_*` (Material icons, vector), `bg_*` (backgrounds), `ic_launcher_*_foreground` (disguise icons) | `ic_delete_forever`, `bg_month_badge`, `ic_mood_3`, `bg_calendar_today` |
| Colours | `md_theme_*` Material 3 roles; `res/color/<widget>_*` state lists | `md_theme_surface_container`, `month_button_stroke` |
| Animations | `nav_enter` / `nav_exit` / `nav_pop_enter` / `nav_pop_exit` (navigation), `fade_in` / `fade_out` (lock screen and setup) | |
| Strings | `strings.xml`: `action_*`, `title_*`, `hint_*`, `empty_*`, `pref_*`, `pref_key_*` (untranslatable preference keys), plurals for counts. `strings_security.xml`: `security_*` and `backup_*`. Areas have their own files: `strings_writing.xml` (editor, drafts, mood, prompts), `strings_tags.xml`, `strings_home.xml`, `strings_search.xml`, `strings_calendar.xml`, `strings_stats.xml`, `strings_backup_trash.xml` (automatic backup, trash, text export), `strings_reminder.xml`, `strings_protect.xml` (Lock now, App icon, backup reminder, private keyboard), `strings_themes.xml`, `strings_dictation.xml`; `strings_discover.xml` and `strings_data.xml` hold older shared ones | `pref_key_theme`, `security_incorrect_pin`, `backup_error_damaged`, `mood_3`, `search_hint` |
| Dimensions, integers | describe the use; per-area files `dimens_writing.xml` and `integers_discover.xml` (with a `values-land` variant) | `screen_padding`, `list_spacing`, `list_bottom_padding_for_fab` |

## Threading

| Where | What runs there |
|---|---|
| Main thread | All UI, `LiveData` observers, sorting previews (`EntryDateComparator.PREVIEWS`), `ResultCallback` / `SecurityExecutor.Callback` results. The home counts (`HomeSummary`), look back and the calendar are small and run here too. |
| `DiaryRepository` single-thread executor | Every write, the trash, the counts, one-time reads (`loadRows`, `loadEntryIds`, `loadTags`), and draft reads and writes, in submission order. Backup export (one-shot read, encryption, writing, read-back verification) and the import's planning and transactional insert. Every task catches its exception and reports it through `onError` on the main thread. |
| Room's query executor | `LiveData` queries; results are re-delivered whenever the table changes, which is how lists refresh after a write. |
| `SecurityExecutor` (thread `DigitalDiary-security`) | PIN and answer hashing (`PinManager`, through `SecureTaskViewModel`), reading the import file, decrypting and parsing it, the import checks. One thread, so checks are serialised and the lockout counters stay consistent. |
| `SearchViewModel`, `StatsViewModel` (one thread each) | Searching and collecting tags; `WordIndex` and `DiaryStats`. Work that was overtaken is skipped, its result dropped. |
| `AutoBackup` (thread `DigitalDiary-backup`) | Changes to its settings and the backup itself, so two backups never overlap and saving an entry never waits for one. |
| `TextExportViewModel` (thread `DigitalDiary-export`) | Finding the entries and writing the PDF or text file. |
| WorkManager | `UpkeepWorker`: submits the trash purge and waits for a due backup. |

Fragments observe with `getViewLifecycleOwner()`, so observers go away with the view. `MainActivity` observes the folder summaries with itself (backup reminder).

Because export encryption runs on the repository executor, writes submitted during an export (for example an entry saved right after tapping Export) wait until the export finishes. The editor's save waits for its callback, so it shows the saving state meanwhile.

## Tests

Run `./gradlew testDebugUnitTest` (JVM) and `./gradlew connectedDebugAndroidTest` (device or emulator). Counts are for version 6.1: **440 JVM tests in 43 classes** and **57 instrumented tests in 12 classes**.

| Test | Type | Tests | Covers |
|---|---|---|---|
| `AppLockTest` | JVM | 16 | Starts locked, re-locks after background, `skipNextLock` / `launchExternal` within and beyond `SKIP_LOCK_MAX_AWAY_MS`, cancel, `lockNow` (locks and withdraws a pending skip). Uses the package-private `onAppBackgrounded(nanos)` / `onAppForegrounded(nanos)` hooks. The write request waits for the unlock and expires. |
| `BackupCryptoTest` | JVM | 17 | `.ddbackup` v1: golden vector, round trips, header layout, NFC passwords, wrong password, tampering, truncation, unknown versions/algorithms, iteration limits, fresh salt and nonce, key wiping. |
| `BackupFilesTest` | JVM | 13 | Encrypted round trips (including the v2 columns), wrong password, authenticated-but-not-CSV, plain v2 CSV (with and without BOM) and v1 files, invalid UTF-8, file-size cap, gzip bomb. |
| `BackupFrequencyTest` | JVM | 9 | When a backup is due: calendar days, ends of months, clock set back, summer time, unknown keys. |
| `CalendarGridTest` | JVM | 10 | Blank cells and rows for any first weekday, six-row months, leap years, every month against `java.util.Calendar`, `epochDay` and weekdays, bad input. |
| `ColourThemeTest` | JVM | 5 | Stored value → palette, unknown values and Wallpaper below API 31 fall back to Indigo. |
| `CredentialHasherTest` | JVM | 14 | PBKDF2 vectors, record format, answer normalisation. |
| `DateLabelsTest` | JVM | 9 | Month, day and weekday labels with a fixed locale, combined labels through an injected `PatternSource`, fallback to `FIXED`, localised month names, UTC round trip, default entry date. |
| `DiaryBackupTest` | JVM | 36 | CSV round trip of tricky text, header v1 and v2 (defaults, bad values, row lengths), empty-group repair, own CSV parser edge cases, `checkImportable` (lengths, impossible dates, whole-list rejection, the message names the date), legacy `==>>`, rejection of bad files. Tags survive a backup; older headers have none. |
| `DiaryStatsTest` | JVM | 21 | Totals, impossible dates, streaks and silence cut at the edges, weekday ties, entry length with gaps, year by year for every kind of period, tags over time, a large diary is quick. |
| `DictationTextTest` | JVM | 18 | Insertion at the cursor: empty field, mid-word, after punctuation or a new line (capitals), whitespace (no double space), replacing a selection. |
| `DraftPolicyTest` | JVM | 9 | Which drafts are offered: content of a new-entry draft, mood, star or tags alone, older/newer/equal drafts of an existing entry, unknown `updated_at`. |
| `EntryDateComparatorTest` | JVM | 9 | Ordering by year, month, day, then `created_at`, then id; `PREVIEWS` with `rowId` for pre-v5 rows. |
| `EntryPagesTest` | JVM | 6 | Order of the pages, entries found, changed dates, a deleted entry replaced by its neighbour, packing ids for the saved state. |
| `EntrySearchTest` | JVM | 8 | Latest entries, accents, tag modes, moods, dates, weekday and whole word, `encode`/`decode`, `Days` numbers. |
| `ExportPeriodTest` | JVM | 8 | Shortcuts (also across New Year), own dates, the dates shown, names and headings. |
| `ExportTextTest` | JVM | 11 | Layout of the text file, month headings, the line with mood and tags, which entries and in which order, dates, progress, file names. |
| `HashtagParserTest` | JVM | 10 | Tags in order, allowed characters, punctuation, `#` inside a word, numbers alone, case-insensitive duplicates, other scripts, line starts, over-long tags. |
| `HomeRowTest` | JVM | 5 | Years open and closed, equality of rows. |
| `HomeSummaryTest` | JVM | 3 | Days this month, impossible dates, empty diary. |
| `ImportPlannerTest` | JVM | 15 | Merging into an existing month, re-import (also after a merge), duplicate months in a file or in the database, same month in another year, orphans (existing folder, new folder per month, folder from the file), ids taken by entries, duplicate ids, the folder sentinel. |
| `LatestJobTest` | JVM | 3 | Overtaken work is not started, late results are dropped. |
| `LauncherAliasesTest` | JVM | 6 | Exactly the default alias is enabled in the manifest, unique keys and names, unknown key → default, target component states for each choice, fallback when none is enabled. |
| `LookBackTest` | JVM | 11 | Same day and week in earlier years, New Year, leap days, random without the last ten. |
| `OldBackupsTest` | JVM | 4 | Backup files of versions 1 to 5 still open. |
| `OwnBackupsTest` | JVM | 10 | Names, keeps five, deletes only its own unchanged files, failed, damaged and interrupted writes. |
| `PasswordBoxTest` | JVM | 4 | Seal and open, a lost, changed or damaged key. |
| `PeriodWordsTest` | JVM | 13 | The minimum numbers, the ratio, order, hidden and common words, accents, Hindi. |
| `PinBufferTest` | JVM | 2 | Append/backspace/take, and that typing more than 12 digits never matches. |
| `PinManagerTest` | JVM | 27 | Setup, checks, wrong-PIN count, persisted lockouts (new instance, reboot), commit-before-hash, reset tokens, malformed records. |
| `PinRulesTest` | JVM | 5 | Length, digits, repeats, runs. |
| `PrivacyPrefsTest` | JVM | 10 | Defaults, keys, bad stored values, days since the last backup, the backup-due rule, the reminder (off, due, anchor for never-backed-up diaries, once a day). |
| `SearchChipsTest` | JVM | 13 | Order, labels and removing of chips, date choices, tags to choose from, the name of what was found. |
| `SearchSnippetTest` | JVM | 10 | Match near the start, case and accents, deep matches with "…" at a word boundary, line breaks, whole words, titles, no match. |
| `StatsLayoutTest` | JVM | 6 | Hidden and moved cards, unknown and new ones, names under bars. |
| `StatsPeriodTest` | JVM | 12 | Weeks, months, years and own dates, arrows, today, the bars of each period. |
| `StreakCalculatorTest` | JVM | 11 | Empty, today only, runs ending today or yesterday (current) or earlier (broken), gaps, same-day duplicates, leap day, year boundary, future entries, input not modified. |
| `TagsTest` | JVM | 6 | Cleaning, storing, comparing, joining with `#words`, counting; `TextFold`. |
| `ThemePrefsTest` | JVM | 3 | `nightModeFor`: explicit Light/Dark, System default by API level, unknown values. |
| `TrashedEntryTest` | JVM | 2 | Days left. |
| `WordCountTest` | JVM | 11 | Spaces, punctuation, apostrophes and hyphens, numbers, accents and combining marks, Devanagari, CJK per character, reading time. |
| `WritingReminderTest` | JVM | 10 | Next trigger later today, tomorrow, exactly now, year end, midnight, both DST changes, a time skipped by DST, invalid minutes, tolerant reading of stored values. |
| `YearMoodsTest` | JVM | 9 | Mood and entries per day, impossible dates, leap day, the usual mood of a month and of a year. |
| `ConfirmDialogFragmentTest` | Instrumented | 2 | A positive answer survives recreation; a negative answer is delivered. |
| `DateLabelsDeviceTest` | Instrumented | 2 | Locale-dependent full, short and month-year labels from `AndroidDatePatterns`. |
| `DayEditFragmentTest` | Instrumented | 2 | A newer draft is offered and restored; saving an entry deleted meanwhile offers Save as new. |
| `DayFragmentTest` | Instrumented | 2 | `FragmentScenario` with a `TestNavHostController`: the "New entry" FAB navigates to `dayEditFragment`; a new-entry draft shows the draft card. |
| `DiaryDaoTest` | Instrumented | 10 | In-memory Room: previews (truncation, tie-break), rows with the whole text, moods of a year, stats rows, `setFavorite`, `deleteEverything`, null group, pre-v5 same-day order, counts with orphans, entries on one day. |
| `DiaryRepositoryTest` | Instrumented | 15 | Timestamps, update of a deleted row, a failed write reported instead of crashing, month undo, drafts, `setFavorite`, saving creates or changes the month, trash (restore, 30 days, imports), import merging months and re-homing an empty-group row, export count, counts and `deleteAll`. |
| `ExportPdfDeviceTest` | Instrumented | 4 | Pages are numbered to the last one, over several pages; the cover has no number and the contents follow it; months and entries that don't fit begin a page. |
| `DiscoverScreensTest` | Instrumented | 11 | Calendar month from the arguments, recreation, swipe and year view; search pre-fills query and filter, dates sheet; statistics opens, also on a year, and keeps its period. |
| `LauncherAliasesDeviceTest` | Instrumented | 2 | Every alias targets the lock screen, which is not exported; switching leaves one launcher entry. |
| `MigrationTest` | Instrumented | 3 | `MigrationTestHelper` 1 → 2 and 2 → 3 keep the data, apply defaults and add the index and the trash; the migrated database opens with Room. |
| `ReadingScreenTest` | Instrumented | 1 | The bar opens the next entry by date. |
| `SecurityCryptoDeviceTest` | Instrumented | 3 | RFC 6070 PBKDF2 vectors and the golden backup on the Android crypto provider; logs timings under the tag `SecurityCryptoTiming`. |

Test helpers: `FakeClock` (manually advanced `Clock`) and `InMemoryKeyValueStore` (can simulate failed commits) for JVM tests; `LiveDataTestUtil` for instrumented ones.

The security, backup, date, writing and discover logic is plain Java behind small interfaces (`KeyValueStore`, `Clock`, `DateLabels.PatternSource`) precisely so that it can be tested on the JVM; keep Android types out of those classes. The JVM tests use plain JUnit 4.13.2 (no Robolectric), so anything that touches `android.*` at run time needs an instrumented test.

Not covered by automated tests: the lock and setup activities, the backup and export UI flows, WorkManager, the real Keystore and folder, and most of the screens' UI beyond the cases above.

## How to make common changes

### Add a field to entries

1. **Entity.** Add a private field with `@ColumnInfo(name = "...", defaultValue = "...")`, a getter and setter, and a default in the `DiaryEntry` constructor.
2. **Migration.** Bump `version` to 4 in `DiaryRoomDatabase`, build so Room exports `4.json`, write `MIGRATION_3_4` in `Migrations` (`ALTER TABLE diary_table ADD COLUMN ...`, and the same for `trash_table`, matching the JSON's `createSql`) and append it to `Migrations.ALL`. Add a case to `MigrationTest`. See [Database version and migrations](#database-version-and-migrations).
3. **Projections.** If lists need it, add it to `DiaryEntryDAO.PREVIEW_COLUMNS` and `EntryPreview`; for search and statistics to `ROW_COLUMNS` and `EntryRow`.
4. **Editor and drafts.** Add the view to `fragment_day_edit.xml` (or `view_editor_fields.xml`); in `DayEditFragment` fill it in `fillForm`, write it in `copyFormInto`, include it in `hasUnsavedChanges`, save any non-text value in `onSaveInstanceState`, and carry it through `buildDraft` / `applyDraft`. A new draft column is a schema change of `entry_draft` too; compare it in `DraftPolicy`.
5. **Display.** `item_entry_page.xml` / `EntryPageAdapter` for the reading screen and `ExportText` for saved files; if it shows in the list, `item_entry.xml` / `DayFragment.EntryViewHolder.bind` and the `areContentsTheSame` check of `EntryListAdapter`.
6. **Backup payload.** Append the column to `DiaryBackup.HEADER`, `toRow` and `parseRow`, and keep reading the current header as an older one (as v6.0 does with `HEADER_V2`, filling defaults); otherwise every existing backup stops importing. Keep the legacy `==>>` reader at 7 fields. Do not change the `.ddbackup` container for this ([SECURITY.md, "Adding format version 2"](SECURITY.md#adding-format-version-2), step 5). If the value has limits, check them in `parseRow` or `checkImportable`.
7. **Older apps.** An older app that opens a backup with a newer header reports it as damaged (`BackupFiles.parseOpened` maps any CSV error to `DAMAGED`). If that matters, detect an unknown newer header and report `UNSUPPORTED_VERSION` instead.
8. **Tests.** Add cases to `DiaryBackupTest` (new header, old headers), `BackupFilesTest` and `MigrationTest`, and test the upgrade on a device with existing data.

### Add a screen or a sheet

1. Create the class and its layout (`fragment_*` for a screen, `sheet_*` for a bottom sheet). A plain bottom sheet extends `BottomSheetDialogFragment` and calls `SecureWindows.apply(getDialog())` in `onStart` (as `MonthPickerSheet` does), or extends `SecureBottomSheet` (as `CalendarDaySheet` and the security sheets do). Dialog windows do not inherit `FLAG_SECURE` from the Activity, so never skip this.
2. Add a `<fragment>` (screen) or `<dialog>` (sheet) destination to `nav_graph.xml`, with `<argument>`s and an `<action>` from each source. Copy the `nav_*` animations for screens; leave them off for sheets. A sheet that navigates on to a screen should `popUpTo` itself inclusive, like `monthPickerSheet`'s `openMonthAction`.
3. Give it an `android:label` (toolbar title) or set the title in code with `NavHelper.setTitle`.
4. Build once so Safe Args generates the `*Args` / `*Directions` classes.
5. Navigate with `NavHelper.navigate(this, SourceDirections.yourAction(...))`; return with `popBackStack()`, leaving a message with `NavHelper.postMessage` if the previous screen should show a Snackbar.
6. Get data from `new ViewModelProvider(this).get(AppViewModel.class)` and observe with `getViewLifecycleOwner()`. Keep UI state that must survive process death in a `SavedStateHandle` ViewModel, with keys that cannot collide with the destination's argument names. Add toolbar items with a `MenuProvider` on the view lifecycle, and confirmation dialogs with `ConfirmDialogFragment` (put what the answer needs in its payload). For writes, pass a `ResultCallback` and check `isAdded()` in it.
7. Strings go in the area's file (`strings_writing.xml`, `strings_search.xml`, `strings_protect.xml`, ...; `strings_security.xml` for security/backup text). Use theme attributes only, never `@color/md_theme_*` or hex colours.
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

- **`SavedStateHandle` keys are prefixed.** A destination's `SavedStateHandle` is pre-filled with its nav arguments, so the ViewModels keep their state under prefixed keys (`search_*`, `calendar_*`, `stats_*`, `pages_*`). A key named `year` or `month` in the calendar would read the argument's `-1` default as saved state.
- **The month-delete Undo of the month screen lives on the activity's container.** `DayFragment` pops back before the Snackbar shows, so it is made on the NavHostFragment's container (Snackbar walks up to the activity's `CoordinatorLayout`), anchored to the FAB of the screen below, and dismissed by a destination listener on the next navigation. The home screen's own month delete uses its own view.
- **Same-day order uses `rowid`.** Entries on the same day are ordered by `created_at`, then `rowid`. Pre-v5 rows all have `created_at` 0, so their order is their insertion order, which export (`ORDER BY rowid`), import (file order) and month undo keep. The `DiaryEntry` comparator has no rowid and falls back to the id text; prefer the preview queries and `EntryDateComparator.PREVIEWS`.
- **Length limits are not in the database.** An entry written before v5.0 can be longer than 200,000 characters; it still exports (export verification uses `DiaryBackup.read`, which does not check lengths), but `checkImportable` refuses that backup until the entry is shortened.
- **Unused code.** `getEntriesInFolder`, `getAllEntries`, `loadEntry` / `getEntryLiveData` and `deleteFolder` (both overloads; the screens use `deleteFolderForUndo`) have no caller. `getAllFolders` and `getEntriesInFolder` run the same SQL with different arguments.
- **The trash is purged only when `Upkeep` runs.** Without the automatic backup there is no background work, so an entry older than 30 days is deleted the next time the app is opened.
- **The backup reminder counts entries from the folder summaries**, so entries whose month folder is missing (possible only with data imported before v5.0) are not counted there; Delete all data counts them.
- **Entries do not follow their month.** Changing a month's month or year updates only the folder row. An entry that is in another month than its date (from before v6.0, or after such a change) stays there, and its card shows the full date, until it is saved with another month or year.
- **Plain alert dialogs** (`Dialogs`) close on rotation instead of being restored. Since v5.0 only dictation's permission dialogs use them.
- **Database not encrypted, small PIN keyspace, toasts and the file picker not covered by `FLAG_SECURE`**: see [SECURITY.md section 1](SECURITY.md#1-threat-model).
