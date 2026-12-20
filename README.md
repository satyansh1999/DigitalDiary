# DigitalDiary

A personal diary app for Android, written in Java. Entries are organised into month folders, stored locally in a Room (SQLite) database, and can be backed up to and restored from a CSV file on shared storage. The app opens behind a hidden-tap passcode screen and locks again whenever it goes to the background.

For how the code is put together and how to change it, see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Features

- **Passcode lock screen.** The app launches into an all-black screen with six invisible tap zones (digits 1-6) and a full-height "check" strip down the middle. Entering the right sequence and tapping the strip opens the diary; three wrong attempts close the app. The passcode is hard-coded (see [Known issues](#known-issues--limitations)).
- **Re-lock.** When the app goes to the background (Home, switching apps, screen off), it locks. Coming back shows the lock screen on top of the screen you were on; the right passcode returns you there, and Back sends the app to the background instead of revealing the diary. The one exception is the trip to the system "All files access" settings page during export/import, which does not re-lock if you return within two minutes.
- **Month folders.** The home screen lists folders such as "March, 2022", sorted by year and month. Add a folder with the floating button (pick a month, optionally change the year), change its month or year with the pencil icon, or delete it (and every entry in it) with the small delete icon.
- **Diary entries.** Opening a folder lists its entries, sorted by date, each showing the day (e.g. "21st"), month and year, a short description (truncated to 100 characters) and the text (truncated to 350 characters).
- **Create / view / edit / delete entries.** Each entry has a date (chosen with a date picker), a description and a free-text body. Tap an entry to read it in full, then use the edit icon in the toolbar to change it. Entries can be deleted from the list, from the edit screen, or all at once by deleting the folder.
- **Export / import.** The overflow menu on the home screen exports every folder and entry to `DigitalDiary/diary.csv` in the root of shared storage, and imports from the same file. Export writes standard CSV with a header row (UTF-8, every field quoted), replacing any existing file. Import also accepts files exported by v1.0 (the older `==>>`-delimited format). It checks the whole file before changing anything, so an invalid file imports nothing; it only adds entries that are not already in the diary and never overwrites existing ones, then reports how many were added and how many were already present. Format details are in [ARCHITECTURE.md](docs/ARCHITECTURE.md#export--import).
- **Delete all data** from the same overflow menu.
- Slide and fade transition animations between screens.

The app has no network access, accounts or cloud sync. All data stays on the device.

## Requirements

| Tool | Version |
|---|---|
| JDK | 17 (required by Android Gradle Plugin 8.13) |
| Android SDK | Platform 35 (`compileSdk`) and matching build tools |
| Android Studio | A release that supports AGP 8.13 (Narwhal 3 Feature Drop, 2025.1.3, or newer) |
| Gradle | 8.14.x, downloaded automatically by the wrapper (`./gradlew`) |
| Device / emulator | Android 5.0 (API 21) or newer |

The SDK location comes from `local.properties` (`sdk.dir=...`) or the `ANDROID_HOME` environment variable. Android Studio writes `local.properties` for you; for command-line builds on a new machine, create it or export `ANDROID_HOME`.

## Build, run and test

Run these from the project root. The path contains spaces, so quote it when you `cd`.

```sh
# Build a debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug

# Build and install on a connected device or running emulator
./gradlew installDebug
adb shell am start -n androidsamples.java.DigitalDiary/.LockScreenActivity

# Local (JVM) unit tests (AppLock, DiaryBackup) -> app/build/reports/tests/testDebugUnitTest/index.html
./gradlew testDebugUnitTest

# Android Lint -> app/build/reports/lint-results-debug.html
./gradlew lintDebug

# Full check used to verify the v2.0 build
./gradlew clean assembleDebug testDebugUnitTest assembleDebugAndroidTest lintDebug
```

`./gradlew connectedDebugAndroidTest` runs the instrumented test on a device, but the existing test fails at runtime; see [Known issues](#known-issues--limitations).

### Android Studio

1. **File > Open** and select the project root folder (the one containing `settings.gradle`).
2. If prompted, set the Gradle JDK to 17 or newer (**Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK**).
3. Let the Gradle sync finish, pick a device, and run the `app` configuration.

## Project structure

```
DigitalDiary/
├── build.gradle                 Root build file: plugin versions (AGP, navigation safe-args)
├── settings.gradle              Plugin and dependency repositories, includes :app
├── gradle.properties            JVM args, android.useAndroidX
├── gradle/wrapper/              Gradle wrapper (8.14.x)
├── docs/ARCHITECTURE.md         Developer guide
└── app/
    ├── build.gradle             SDK levels, version code/name, dependencies
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml                 Activities (only the lock screen is exported), storage permissions
        │   ├── java/androidsamples/java/DigitalDiary/
        │   │   ├── DiaryApplication.java           Initialises the repository and AppLock at start-up
        │   │   ├── AppLock.java                    Locked/unlocked state; re-locks when the app is backgrounded
        │   │   ├── LockScreenActivity.java         Passcode screen (launcher activity, also used to re-lock)
        │   │   ├── MainActivity.java               Hosts the navigation graph; shows the lock screen if locked; shared helpers
        │   │   ├── MonthFragment.java              Home: month folders, export/import/delete-all
        │   │   ├── DiaryBackup.java                Backup file format: CSV writer, CSV + legacy reader, validation
        │   │   ├── MonthPicker.java                Create or edit a month folder
        │   │   ├── DayFragment.java                Entries of one folder
        │   │   ├── DayViewFragment.java            Read-only view of one entry
        │   │   ├── DayEditFragment.java            Create or edit an entry
        │   │   ├── DatePickerFragment.java         Date picker dialog for DayEditFragment
        │   │   ├── AppViewModel.java               ViewModel used by all screens
        │   │   ├── DiaryRepository.java            Singleton; builds the DB, runs writes and backup I/O off the main thread
        │   │   ├── DiaryRoomDatabase.java          Room database (version 1)
        │   │   ├── DiaryEntryDAO.java              SQL queries
        │   │   ├── DiaryEntry.java                 Room entity (folders and entries share this table)
        │   │   ├── DiaryTypeConverters.java        UUID <-> String for Room
        │   │   └── entryCompare.java               Sorts by year, month, day
        │   └── res/                                Layouts, menus, nav graph, themes, animations
        ├── test/                                   JVM unit tests (AppLockTest, DiaryBackupTest, ExampleUnitTest)
        └── androidTest/                            Instrumented tests (DayEditFragmentTest)
```

## Known issues / limitations

- **Weak lock screen.** The passcode is a constant in [LockScreenActivity.java](app/src/main/java/androidsamples/java/DigitalDiary/LockScreenActivity.java), so anyone with the APK can read it, and it cannot be changed in the app. Three wrong attempts only close the app, so they do not slow down guessing. The window is not marked secure (`FLAG_SECURE`), so the Recents thumbnail can show diary text and screenshots are allowed. The database is not encrypted, `allowBackup` is `true`, and exported backups are plain text in shared storage. Do not rely on it to protect sensitive data.
- **Storage permission.** On Android 11+ export/import needs "All files access" (`MANAGE_EXTERNAL_STORAGE`). Google Play restricts this permission, so the app in its current form is not suitable for Play distribution. On Android 10 the app does not request legacy storage, so writing to the shared-storage folder is likely to fail. After granting the permission, tap Export/Import again; the action does not resume on its own.
- **Import only adds.** An entry that is both in the diary and in the backup keeps its current version; import does not restore the backed-up text. Importing a backup on top of different data can therefore leave a mix of both.
- **Old backups with `==>>` in the text.** In the v1.0 format a diary text containing `==>>` is ambiguous; such files usually fail validation and import nothing.
- **Renaming a folder does not move its entries.** Entries keep their own day/month/year, and the date picker allows any date, so an entry's date can differ from its folder's.
- **Dark theme is disabled.** `MainActivity` forces light mode, so `values-night` resources are not used after the lock screen.
- **Instrumented test fails at runtime.** `DayEditFragmentTest` compiles but launches `DayFragment` without its required `group` argument and without a host activity implementing `DayFragment.Callbacks`. The JVM unit tests cover only `AppLock` and `DiaryBackup`.
- **Dependencies pinned for minSdk 21.** The AndroidX versions in use, including `lifecycle-process` 2.9.0, are the newest that support API 21; newer ones need minSdk 23 or 24. opencsv 4.6 pulls in commons-text 1.3 and commons-beanutils 1.9.3, which have published security advisories (the affected code paths are not used); moving to opencsv 5.x is a follow-up.
- **Deprecation warnings.** javac reports deprecation warnings for the fragment options-menu APIs, `onBackPressed`, `setStatusBarColor`, `Resources.getColor`, `overridePendingTransition`, `Environment.getExternalStorageDirectory` and `android.R.string.yes/no`. Lint reports 0 errors and 46 warnings.

More detail, with file references, is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#known-bugs-and-quirks).

## Changelog

### v2.0 (versionCode 2): toolchain modernisation and bug fixes

Toolchain:
- Gradle wrapper 8.14.x; Android Gradle Plugin 8.13.2, declared in `plugins {}` blocks with `pluginManagement` in `settings.gradle`.
- `compileSdk` 35, `targetSdk` 34 (was 30; kept below 35 to avoid API 35's forced edge-to-edge layout), `minSdk` 21, Java 17.
- Manifest `package` attribute replaced by `namespace` in `app/build.gradle`.
- Dependencies upgraded: appcompat 1.7.1, material 1.13.0, constraintlayout 2.2.1, recyclerview 1.4.0, preference 1.2.1, Room 2.7.2, Navigation and safe-args 2.9.8 (was 2.4.0-alpha02). Added `lifecycle-process` 2.9.0 for the re-lock. opencsv 4.6 now excludes `commons-logging`, which caused a lint error.
- Removed the unused `legacy-support-v4` dependency and Jetifier.
- Fixed `DayEditFragmentTest` so it compiles (it still fails at runtime).
- Added a root `.gitignore` and stopped tracking `.gradle/`, `local.properties` and generated `.idea` files; added this README and the architecture guide, plus code comments.

Bug fixes:
- **Lock screen could be bypassed.** `MainActivity` is no longer exported and has no intent filter, so it cannot be started directly. The app now locks again when it goes to the background and shows the lock screen over the current screen when it returns (`AppLock`). Three wrong attempts now close the whole task (`finishAffinity()`) instead of calling `System.exit(0)`.
- **Import crashed on entries that already exist** (for example re-importing your own backup). Import now skips them and reports "N added, M already present".
- **Backup format.** Export now writes real CSV with a header row, quoting every field, so text containing commas, quotes, newlines or `==>>` round-trips. Old `==>>` backups still import.
- **Partial imports.** The whole file is read and validated before anything is inserted, and all rows are inserted in one transaction; an invalid file imports nothing and the toast says why.
- **Export and import did file I/O on the main thread.** Both now run on the repository's background thread, and export reads the table with a one-shot query instead of a `LiveData` observer. The imported file's contents are no longer written to the log.
- **Wrong dialog text.** The export/import confirmations now name `diary.csv` in the `DigitalDiary` folder, and the import dialog is titled "Import data".
- **Storage permission flow.** Android 11+ opens the app's own "All files access" page (`ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`, falling back to the all-apps list), and on return checks the permission itself rather than the result code. Android 10 and below now get a result callback. Either way a toast says whether access was granted.
- **Crashes on taps before data loaded.** Folder delete, entry edit, entry save/delete and folder edit are ignored (or disabled) until their data has loaded.
- **Observer leaks.** Fragments observe `LiveData` with `getViewLifecycleOwner()` instead of the activity.
- **Edit screen.** The form is filled only on first load, so typing is no longer overwritten when the data changes; Save shows "Entry updated" for edits; the picked date survives rotation and process death; deleting an entry returns to the folder's entry list instead of its deleted view screen.
- **Folder editing.** `MonthPicker` uses `ViewModelProvider`, shows the folder's own year in edit mode, and only accepts years 1-9999 (the range import accepts).
- **Date picker** now opens on the date being edited (today for a new entry) instead of always today.
- Added 23 JVM unit tests for `AppLock` and `DiaryBackup`.

### v1.0 (versionCode 1): original build, 2021-2022
- November 2021: month folders, diary entries, passcode lock screen, colour scheme.
- July 2022: CSV export and import.
