# Digital Diary

A private diary app for Android, written in Java. Entries are grouped by month and stored on the device in a Room (SQLite) database. The app opens behind an all-black PIN lock screen, locks again whenever it leaves the foreground, and backs up to encrypted `.ddbackup` files that you save wherever you like through the system file picker.

- How the code is organised and how to change it: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- PIN storage, lockout, screen protection and the backup file format: [docs/SECURITY.md](docs/SECURITY.md)

## Features

**PIN lock**
- **First-run setup.** On first launch the app walks you through: a welcome screen that explains the hidden lock screen, choosing a PIN (5 to 12 digits from 1 to 6, no simple patterns such as 11111 or 12345), confirming it, an optional practice run on the lock screen with its zones outlined, and a security question with an answer.
- **Stealth lock screen.** The lock screen is completely black with nothing visible. Tap your PIN on six invisible zones (1 and 2 in the top corners, 3 and 4 at the middle of the left and right edges, 5 and 6 in the bottom corners), then tap the strip down the middle to unlock.
- **Wrong guesses.** A wrong PIN shows "Incorrect PIN". From the second wrong PIN in a row the message also reminds you how to reset a forgotten PIN. From the fifth wrong attempt in a row the app makes you wait before the next try (30 seconds, growing to 60 minutes) and closes itself. The wait survives restarting the app or the phone.
- **Re-lock.** Leaving the app (Home, switching apps, screen off) locks it. When you come back, the lock screen appears on top of the screen you were on, and the right PIN takes you back there.
- **Forgot PIN.** With no digits typed, hold the middle strip for 2 seconds. Answer your security question, then enter a new PIN twice. Answers ignore case, spaces and punctuation. Wrong answers have their own, stricter waits (up to 24 hours).
- **Change PIN / Change security question** in Settings (both ask for the current PIN).
- **Screen protection.** Diary screens, sheets and dialogs are hidden from screenshots, screen recordings and the Recents thumbnail.

**Months and entries**
- **Home screen.** Your months ("March 2026"), newest first, each with its number of entries. **New month** opens a bottom sheet with a year (arrows or typing) and a grid of twelve months; choosing a month that already exists offers to open it. A month's ⋮ button or a long press offers **Change month** and **Delete month** (which tells you how many entries will be deleted).
- **Month screen.** The month's entries, oldest first. Each card shows the day and weekday, the Title ("Untitled" if empty) and the first lines of the text. An entry dated outside the month shows its full date. **New entry** (or **Write first entry** on an empty month) opens the editor. Swipe an entry left or right, or long-press it and pick Delete, to delete it with **Undo**. The toolbar menu has Change month and Delete month.
- **Reading an entry.** Tap an entry to see its full date, Title and text (both can be selected and copied). The toolbar has Edit and, in the overflow menu, Delete.
- **Writing an entry.** The editor has a date button (opens a calendar), a Title field and the text, with Save (✓) in the toolbar. A new entry starts on today's date if today is in that month, otherwise on the 1st. Leaving with unsaved changes asks "Discard changes?". A new entry with no Title and no text is not saved.
- **Dictation (Android 13+).** Tap the microphone button next to the date to dictate instead of typing, and tap it again to stop. Your phone's own on-device speech recogniser does the work, so it works offline and audio never leaves the phone and is never stored. Live text appears above the entry, and each finished phrase goes in at the cursor of the Title or text, with spacing and capitals handled for you. Nothing is saved until you tap Save. The first time, the app asks for the **microphone permission**; if you have turned it off for good, it offers to open the app's settings page. If the offline speech pack for your phone's language isn't installed, the app says so and offers to download it. The button is hidden on Android 12 and older and on phones without an on-device recogniser.

**Settings** (gear icon on the home screen)
- **Security:** Change PIN, Change security question.
- **Backup:** Export backup, Import backup (see below).
- **Appearance:** Theme: System default, Light or Dark. **Colour theme:** a sheet with a preview of each palette: Indigo (default), Wallpaper (your wallpaper's colours, Android 12+), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine and Dracula. Every palette has a light and a dark version and works with any Theme setting. The lock screen stays black whatever you choose.
- **Data:** Delete all data. Asks for your PIN, then shows how many months and entries will be deleted, with an **Export first** button.
- **About:** app name and version.

**Encrypted backups**
- **Export backup** asks for a backup password (at least 8 characters; 12 or more is recommended), then opens the system "save" picker with the suggested name `DigitalDiary-yyyy-MM-dd.ddbackup`. The file is encrypted, written, then read back and checked; if the check fails it is deleted. The backup password is separate from your PIN and cannot be recovered.
- **Import backup** opens the system file picker. An encrypted backup asks for its password ("Wrong password." keeps the prompt open). Import only adds months and entries you do not have yet and never changes existing ones; the result reads "Imported: N added, M already present".
- Unencrypted backups made by older versions of the app (`diary.csv`) can still be imported, after a confirmation that they are not encrypted.

The app's only permission is the microphone (`RECORD_AUDIO`), used for dictation and asked for the first time you tap the mic. It has no internet access, no storage access, and no accounts or sync. Android cloud backup and device-to-device transfer are turned off, so use **Export backup** to move your diary to another phone.

## Requirements

| Tool | Version |
|---|---|
| JDK | 17 (required by Android Gradle Plugin 8.13) |
| Android SDK | Platform 35 (`compileSdk`) and matching build tools |
| Android Studio | A release that supports AGP 8.13 (Narwhal 3 Feature Drop, 2025.1.3, or newer) |
| Gradle | 8.14.9, downloaded automatically by the wrapper (`./gradlew`) |
| Device / emulator | Android 5.0 (API 21) or newer |

The SDK location comes from `local.properties` (`sdk.dir=...`) or the `ANDROID_HOME` environment variable. Android Studio writes `local.properties` for you; for command-line builds on a new machine, create it or export `ANDROID_HOME`.

## Build, run and test

Run these from the project root. The path contains spaces, so quote it when you `cd`.

```sh
# Debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug

# Build and install on a connected device or running emulator, then launch it
./gradlew installDebug
adb shell am start -n io.github.satyanshs.digitaldiary/.LockScreenActivity

# JVM unit tests -> app/build/reports/tests/testDebugUnitTest/index.html
./gradlew testDebugUnitTest

# Instrumented tests (needs a connected device or emulator)
./gradlew connectedDebugAndroidTest

# Android Lint -> app/build/reports/lint-results-debug.html
./gradlew lintDebug
```

**Screenshots while testing.** Every window is marked `FLAG_SECURE`, so screenshots, screen recordings and screenshot-based UI tests show a black screen. For a debug build that allows them, add `-PallowScreenshots`:

```sh
./gradlew installDebug -PallowScreenshots
```

This only sets `BuildConfig.SECURE_WINDOWS` to `false` in debug builds; release builds always protect the screen. Build again without the flag before using the app for real.

There is no release signing configuration in the project, so `./gradlew assembleRelease` produces an unsigned APK that must be signed before it can be installed.

### Android Studio

1. **File > Open** and select the project root folder (the one containing `settings.gradle`).
2. If prompted, set the Gradle JDK to 17 or newer (**Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK**).
3. Let the Gradle sync finish, pick a device, and run the `app` configuration.

## Migrating from the old app (v1/v2)

Version 3.0 has a new application ID, `io.github.satyanshs.digitaldiary`. The old app (`androidsamples.java.DigitalDiary`, versions 1.0 and 2.0) is a separate app on your phone, and v3.0 cannot read its data directly. Move your diary with a backup file:

1. **In the old app**, open the overflow menu on the home screen and choose Export Data. It writes `DigitalDiary/diary.csv` to the root of the phone's shared storage. On Android 11 and newer the old app first asks for "All files access"; allow it, then tap Export Data again.
2. **Install Digital Diary 3.0** (see [Build, run and test](#build-run-and-test)) and open it.
3. **Set your PIN** and security question in the first-run setup.
4. In v3.0, go to **Settings > Import backup** and pick `DigitalDiary/diary.csv` in the file picker.
5. The app warns that this is an **unencrypted older backup** and says how many entries it contains. Choose **Import**.
6. Check that your months and entries are there, then go to **Settings > Export backup** and save an encrypted `.ddbackup` file somewhere safe. Remember its backup password.
7. **Delete the plain `DigitalDiary/diary.csv`** with a file manager: anyone or any app with storage access can read it.
8. **Uninstall the old app.** Uninstalling deletes its database, so do this only after step 6.

Both old formats import: the v2.0 CSV with a header row, and the v1.0 file with `==>>` between fields.

## Project structure

```
DigitalDiary/
├── build.gradle                Plugin versions (AGP, Navigation Safe Args)
├── settings.gradle             Repositories, includes :app
├── gradle.properties           JVM args, android.useAndroidX
├── gradle/wrapper/             Gradle wrapper (8.14.9)
├── docs/
│   ├── ARCHITECTURE.md         Developer guide
│   └── SECURITY.md             Threat model, PIN storage, lockout, .ddbackup format
└── app/
    ├── build.gradle            SDK levels, version, dependencies, SECURE_WINDOWS / -PallowScreenshots
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml     3 activities, RECORD_AUDIO only, Android backup off
        │   ├── java/io/github/satyanshs/digitaldiary/
        │   │   ├── DiaryApplication, MainActivity          App start-up; single host Activity
        │   │   ├── MonthFragment, MonthPickerSheet         Home (months) and the month bottom sheet
        │   │   ├── DayFragment, DayViewFragment,           Entries of a month, entry view, editor
        │   │   │   DayEditFragment
        │   │   ├── SettingsFragment, ThemePrefs            Settings screen, Theme and Colour theme settings
│   │   ├── ColourTheme, ColourThemeSheet, ...      Colour palettes and their picker
│   │   ├── DictationController, DictationText      On-device dictation in the editor
        │   │   ├── NavHelper, Dialogs, DateLabels          UI helpers
        │   │   ├── AppViewModel, DiaryRepository,          Data layer (Room)
        │   │   │   DiaryRoomDatabase, DiaryEntryDAO,
        │   │   │   DiaryEntry, FolderSummary, ...
        │   │   ├── AppLock, LockScreenActivity,            Lock screen, first-run setup, PIN logic
        │   │   │   PinSetupActivity, PinManager, ...
        │   │   ├── PinFlows, PinSheet,                     PIN and security-question sheets
        │   │   │   SecurityQuestionSheet, ...
        │   │   ├── BackupFlows, BackupController,          Encrypted export/import
        │   │   │   BackupViewModel, BackupCrypto,
        │   │   │   BackupFiles, DiaryBackup, ...
        │   │   └── SecureWindows, SecureBottomSheet, ...   FLAG_SECURE helpers
        │   └── res/                    Layouts, menus, nav graph, themes (values, values-night,
        │                               values-v23, values-v27), strings, settings.xml
        ├── test/                       JVM unit tests (13 test classes, plus FakeClock and InMemoryKeyValueStore)
        └── androidTest/                Instrumented tests (DayFragmentTest, SecurityCryptoDeviceTest)
```

Every class is listed with its role in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#layers).

## Known issues / limitations

- **The database is not encrypted.** The PIN protects the app's screens, not the files. Someone with root access, a forensic copy of an unlocked phone, or a debuggable build and `adb` can read the Room database and the PIN preferences directly. See [docs/SECURITY.md](docs/SECURITY.md#1-threat-model).
- **Small PIN keyspace.** Only the digits 1 to 6 exist, so a 5-digit PIN has 7,776 combinations. The persisted lockout is what slows guessing down. Someone with root can reset the lockout counters.
- **No way back without the PIN and the answer.** If you forget both, the diary cannot be opened; clearing the app's data deletes the diary too. A lost backup password cannot be recovered either.
- **Import only adds.** An entry that is both in the diary and in the backup keeps its current version, so importing a backup over different data leaves a mix of both.
- **Old backups with `==>>` in the text.** In the v1.0 format a text containing `==>>` is ambiguous; such files usually fail validation and import nothing.
- **Entry dates are not tied to their month.** The editor accepts any date and the entry stays in the month it was written in (its card then shows the full date). Changing a month's month or year does not change its entries' dates.
- **Not everything is screen-protected.** Toasts and the system file picker belong to Android, not to the app, so `FLAG_SECURE` does not cover them.
- **Confirmation dialogs close on rotation.** The plain alert dialogs (delete, discard) are not restored after the screen rotates.
- **Dependencies pinned for minSdk 21.** appcompat 1.7.1, Room 2.7.2, fragment 1.8.9, Navigation 2.9.8 and lifecycle 2.9.0 are the newest versions that support API 21; newer ones need minSdk 23. Lint lists them as outdated. opencsv 4.6 pulls in commons-text 1.3 and commons-beanutils 1.9.3, which have published security advisories (the affected code paths are not used); moving to opencsv 5.x is a follow-up.
- **targetSdk 34.** It is kept below 35 to avoid API 35's forced edge-to-edge layout. Lint warns about it (`OldTargetApi`), and Google Play requires newer target levels for new releases.
- **Deprecated APIs.** With `-Xlint:deprecation`, javac reports 9 warnings: `overridePendingTransition`, `Window.setStatusBarColor` / `setNavigationBarColor`, `SOFT_INPUT_ADJUST_RESIZE` and `AccessibilityNodeInfoCompat.setBoundsInParent` (in `PinPadView`).
- **Release builds are not signed** (no signing configuration) and not minified.

## Changelog

### v4.0 (versionCode 4): colour themes and dictation

- **Colour themes.** Settings > Colour theme picks one of eight palettes: Indigo (the v3.0 look), Wallpaper (Material dynamic colour, Android 12+), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine and Dracula, each in light and dark, with text contrast checked against WCAG AA. The picker is a bottom sheet with a preview of each palette, and a choice applies at once. The stealth lock screen is unaffected.
- **Dictation.** A microphone button in the entry editor dictates into the Title or text with Android's on-device speech recogniser in a continuous session (Android 13+). No cloud recognition, no stored audio, and recognised text is never logged. Adds the `RECORD_AUDIO` permission, the app's first. Design and deviations: [docs/plans/speech-to-text.md](docs/plans/speech-to-text.md).
- The forgot-PIN gesture is hinted after the second wrong PIN in a row and on lockout.

### v3.0 (versionCode 3): new app ID, redesign, user PIN and encrypted backups

Rename and clean-up:
- New application ID and Java package `io.github.satyanshs.digitaldiary` (was `androidsamples.java.DigitalDiary`), so v3.0 installs as a new app; see [Migrating from the old app](#migrating-from-the-old-app-v1v2). App name "Digital Diary". Database file renamed to `digital_diary.db`.
- Removed strings, colours, drawables and names left over from the expense app, journal template and course sample the project started from. Consistent code terms: folders and entries (`getAllFolders`, `getEntriesInFolder`, `deleteFolder`, `DiaryEntry.FOLDER_GROUP`, `EntryDateComparator`, `diaryEntryDao`).
- Replaced the template unit test with real tests; `DayFragmentTest` (was `DayEditFragmentTest`) now runs on a device.

UI redesign:
- Material 3 theme with light and dark palettes; dark mode is back, with a Theme setting (System default / Light / Dark).
- Toolbar with titles and an Up arrow, connected to Navigation. No static `NavController` or Activity callback interfaces.
- Home: month cards with a badge and entry count, newest first; ⋮ / long-press menu; empty state; "New month" button.
- Month picking moved to a bottom sheet with a year stepper and a month grid; an existing month can be opened from it.
- Month screen: cards with day, weekday, Title and preview; swipe or long-press to delete with Undo; accessibility actions.
- Entry view with full date and selectable text; editor with a Material date picker, Save in the toolbar, "Discard changes?" and a sensible default date.
- New Settings screen. Export, import and delete-all moved there from the home menu; delete-all now asks for the PIN and offers "Export first".

Security and backup:
- The hard-coded passcode is gone. Users choose a PIN in a first-run setup, stored as a salted PBKDF2 hash. Change PIN and change security question in Settings.
- Hidden "forgot PIN" (hold the middle strip for 2 seconds) with a security question.
- Persistent, growing lockout after wrong PINs and wrong answers, which survives restarts, reboots and clock changes.
- `FLAG_SECURE` on every window (debug builds made with `-PallowScreenshots` skip it).
- Backups are encrypted `.ddbackup` files (AES-256-GCM, key from the backup password) saved and opened through the system file picker. Old plain CSV backups can still be imported after a confirmation.
- No storage permissions (the "All files access" flow is gone), and Android cloud backup and device transfer are disabled.

### v2.0 (versionCode 2): toolchain modernisation and bug fixes

Toolchain:
- Gradle wrapper 8.14.x; Android Gradle Plugin 8.13.2, declared in `plugins {}` blocks with `pluginManagement` in `settings.gradle`.
- `compileSdk` 35, `targetSdk` 34 (was 30; kept below 35 to avoid API 35's forced edge-to-edge layout), `minSdk` 21, Java 17.
- Manifest `package` attribute replaced by `namespace` in `app/build.gradle`.
- Dependencies upgraded: appcompat 1.7.1, material 1.13.0, constraintlayout 2.2.1, recyclerview 1.4.0, preference 1.2.1, Room 2.7.2, Navigation and safe-args 2.9.8 (was 2.4.0-alpha02). Added `lifecycle-process` 2.9.0 for the re-lock. opencsv 4.6 now excludes `commons-logging`, which caused a lint error.
- Removed the unused `legacy-support-v4` dependency and Jetifier.
- Fixed `DayEditFragmentTest` so it compiles (it still failed at runtime).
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
