# Digital Diary

A private diary app for Android, written in Java. Entries are grouped by month and stored on the device in a Room (SQLite) database. The app opens behind an all-black PIN lock screen, locks again whenever it leaves the foreground, and backs up to encrypted `.ddbackup` files that you save wherever you like through the system file picker.

- How the code is organised and how to change it: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- PIN storage, lockout, screen protection and the backup file format: [docs/SECURITY.md](docs/SECURITY.md)

## Features

**PIN lock**
- **First-run setup.** On first launch the app walks you through: a welcome screen that explains the hidden lock screen, choosing a PIN (5 to 12 digits from 1 to 6, no simple patterns such as 11111 or 12345), confirming it, an optional practice run on the lock screen with its zones outlined, and a security question with an answer.
- **Stealth lock screen.** The lock screen is completely black with nothing visible. Tap your PIN on six invisible zones (1 and 2 in the top corners, 3 and 4 at the middle of the left and right edges, 5 and 6 in the bottom corners), then tap the strip down the middle to unlock. On Android 12 and newer the system splash screen is black too, so the app icon does not flash before it.
- **Wrong guesses.** A wrong PIN shows "Incorrect PIN". From the second wrong PIN in a row the message also reminds you how to reset a forgotten PIN. From the fifth wrong attempt in a row the app makes you wait before the next try (30 seconds, growing to 60 minutes). The wait survives restarting the app or the phone. On a cold start the app closes itself; on the lock screen shown over an open diary it only goes to the background, so an entry you were writing is kept.
- **Re-lock.** Leaving the app (Home, switching apps, screen off) locks it. When you come back, the lock screen appears on top of the screen you were on, and the right PIN takes you back there. Nothing of the diary shows before the lock screen covers it.
- **Lock now.** The lock icon on the home screen (or Settings > Lock now) locks the diary straight away.
- **Forgot PIN.** With no digits typed, hold the middle strip for 2 seconds. Answer your security question, then enter a new PIN twice. Answers ignore case, spaces and punctuation. Wrong answers have their own, stricter waits (up to 24 hours).
- **Change PIN / Change security question** in Settings (both ask for the current PIN).
- **Screen protection.** Diary screens, sheets and dialogs are hidden from screenshots, screen recordings and the Recents thumbnail.
- **Disguised app icon.** Settings > App icon lets the app appear in your app list as "Notes", "Calculator" or "Weather" instead of Digital Diary. The launcher may take a moment to update, and home-screen shortcuts to the app may disappear (add it again from the app list).

**Months and entries**
- **Home screen.** Your months ("March 2026"), newest first, each with its number of entries. The toolbar has Search, Calendar, Settings and Lock now, and Statistics in the ⋮ menu. **New month** opens a bottom sheet with a year (arrows or typing) and a grid of twelve months; choosing a month that already exists offers to open it. A month's ⋮ button or a long press offers **Change month** and **Delete month**, which tells you how many entries will be deleted and can be undone from the message at the bottom of the screen.
- **On this day.** When you wrote on today's date in earlier years, a card at the top of the home screen lists those entries ("1 year ago", ...); tap one to read it.
- **Month screen.** The month's entries, oldest first. Each card shows the day and weekday, the Title ("Untitled" if empty), a star for favourites, the mood and the first lines of the text. An entry dated outside the month shows its full date. **New entry** (or **Write first entry** on an empty month) opens the editor. Swipe an entry left or right, or long-press it and pick Delete, to delete it with **Undo**. The toolbar menu has Change month and Delete month (with Undo).
- **Reading an entry.** Tap an entry to see its full date, Title, mood, word count and reading time, its **#tags**, and the text (Title and text can be selected and copied). Tapping a tag searches for it. The toolbar has a star to add or remove the entry from favourites, Edit and, in the overflow menu, Delete.
- **Writing an entry.** The editor has a date button (opens a calendar), an optional mood (five faces, Awful to Great; tap the selected one again to clear it), a Title field and the text, with a favourite star and Save (✓) in the toolbar. A word count shows as you write. A new entry starts on today's date if today is in that month, otherwise on the 1st. Leaving with unsaved changes asks "Discard changes?". A new entry with no Title, text, mood or star is not saved. Titles can have up to 500 characters and entries up to 200,000.
- **Writing prompts.** When an entry is empty, a "Need inspiration?" chip offers a random prompt; **Use** puts it in the Title (or at the top of the text).
- **Drafts.** While you type, the editor keeps a private draft on the device (also when you leave the app or it locks). If the app is closed before you save, the month shows "Unsaved draft from ..." with **Continue**, and opening the entry offers **Restore unsaved draft?**. Drafts are never backed up and are deleted once the entry is saved or discarded.
- **Saving.** The editor closes only when the entry is really saved. If saving fails, your text stays on screen (and in the draft) with a **Retry** button. If the entry was deleted meanwhile, you can save your text as a new entry.
- **Private keyboard.** The editor and the search field ask your keyboard not to learn from what you type (incognito mode in Gboard). On by default; Settings > Private keyboard turns it off. Some keyboards may ignore the request.
- **Dictation (Android 13+).** Tap the microphone button next to the date to dictate instead of typing, and tap it again to stop. Your phone's own on-device speech recogniser does the work, so it works offline and audio never leaves the phone and is never stored. Live text appears above the entry, and each finished phrase goes in at the cursor of the Title or text, with spacing and capitals handled for you. Nothing is saved until you tap Save. The first time, the app asks for the **microphone permission**; if you have turned it off for good, it offers to open the app's settings page. If the offline speech pack for your phone's language isn't installed, the app says so and offers to download it. The button is hidden on Android 12 and older and on phones without an on-device recogniser.
- **Dates** follow your phone's language and region (for example "Sunday, December 20, 2026" in the US, "Sunday 20 December 2026" in the UK).

**Search, calendar and statistics** (all computed on the device)
- **Search** (magnifier on the home screen) looks through titles and text as you type. Filters narrow it to favourites, a mood or a year. Each result shows the date, the title and a snippet with the match highlighted.
- **Calendar** shows a month at a glance with the days you wrote on marked; ‹ › and Today change the month, and tapping the title picks a month and year. Tap a day to read its entries or to write one for that day (creating the month if your diary doesn't have it yet).
- **Statistics** (⋮ > Statistics): entries, approximate words, entries this year, favourites, your current and longest streak (days in a row with an entry), your most active weekday, entries per month of this year and your moods.

**Settings** (gear icon on the home screen)
- **Security:** Change PIN, Change security question, Lock now, Private keyboard.
- **Privacy:** App icon (Digital Diary, Notes, Calculator or Weather).
- **Backup:** Export backup (its summary shows when you last exported: never, today, yesterday or N days ago), Import backup (see below), **Backup reminder**: Off, 7, 14, 30 (default) or 90 days. When your last backup is older than that, the home screen shows a message with an **Export** button, at most once a day and only while the diary is unlocked; it is never a notification.
- **Appearance:** Theme: System default, Light or Dark. **Colour theme:** a sheet with a preview of each palette: Indigo (default), Wallpaper (your wallpaper's colours, Android 12+), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine and Dracula. Every palette has a light and a dark version and works with any Theme setting. The lock screen stays black whatever you choose.
- **Data:** Delete all data. Asks for your PIN, then shows how many months and entries will be deleted (every stored entry is counted), with an **Export first** button. After deleting, the app compacts its database so the deleted text is not left behind in its files.
- **About:** app name and version.

**Encrypted backups**
- **Export backup** asks for a backup password (at least 8 characters; 12 or more is recommended), then opens the system "save" picker with the suggested name `DigitalDiary-yyyy-MM-dd.ddbackup`. The file is encrypted, written, then read back and checked; if the check fails it is deleted. The message reads "Backup saved (N entries)". The backup password is separate from your PIN and cannot be recovered. Favourites, moods and creation times are backed up; drafts are not.
- **Import backup** opens the system file picker. An encrypted backup asks for its password ("Wrong password." keeps the prompt open). Import only adds entries you do not have yet and never changes existing ones. A month you already have is not created twice: the backup's entries are added to your existing month. Entries whose month is missing from the backup get their month back. The result reads "Imported: N added, M already present", plus "Months merged with yours: K" when that happened.
- **Safer imports.** A backup with an impossible date (like 31 February) or an entry longer than the app allows (500 characters for a title, 200,000 for an entry) is refused with a message that names the date; nothing is imported.
- Unencrypted backups made by older versions of the app (`diary.csv`) can still be imported, after a confirmation that they are not encrypted. Backups made by v3.0 and v4.0 import as before.

The app's only permission is the microphone (`RECORD_AUDIO`), used for dictation and asked for the first time you tap the mic. It has no internet permission, no storage access, no notifications, and no accounts or sync; search, the calendar and statistics run on the device. Android cloud backup and device-to-device transfer are turned off, so use **Export backup** to move your diary to another phone.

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
adb shell am start -n io.github.satyanshs.digitaldiary/.LauncherDefault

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

There is no release signing configuration in the project, so `./gradlew assembleRelease` produces an unsigned APK that must be signed before it can be installed. Release builds are shrunk with R8 (`minifyEnabled`, `shrinkResources`; rules in `app/proguard-rules.pro`), which also strips `Log.v/d/i` calls; the release APK is about 2.5 MB.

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
│   ├── SECURITY.md             Threat model, PIN storage, lockout, .ddbackup format, protect features
│   └── plans/                  Design notes (speech-to-text, v5)
└── app/
    ├── build.gradle            SDK levels, version, dependencies, R8 for release, SECURE_WINDOWS / -PallowScreenshots
    ├── proguard-rules.pro      R8 keep rules; strips Log.v/d/i from release builds
    ├── schemas/                Room schema JSON for each database version (1, 2)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml     3 activities, 4 launcher aliases, RECORD_AUDIO only, Android backup off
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
        ├── test/                       JVM unit tests (267 tests in 24 classes, plus FakeClock and InMemoryKeyValueStore)
        └── androidTest/                Instrumented tests (45 tests in 10 classes: DAO, repository, migration,
                                        screens, dialogs, launcher aliases, crypto)
```

Every class is listed with its role in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#layers).

## Known issues / limitations

- **The database is not encrypted.** The PIN protects the app's screens, not the files. Someone with root access, a forensic copy of an unlocked phone, or a debuggable build and `adb` can read the Room database (entries and unsaved drafts) and the PIN preferences directly. See [docs/SECURITY.md](docs/SECURITY.md#1-threat-model).
- **Small PIN keyspace.** Only the digits 1 to 6 exist, so a 5-digit PIN has 7,776 combinations. The persisted lockout is what slows guessing down. Someone with root can reset the lockout counters.
- **No way back without the PIN and the answer.** If you forget both, the diary cannot be opened; clearing the app's data deletes the diary too. A lost backup password cannot be recovered either.
- **Import only adds.** An entry that is both in the diary and in the backup keeps its current version, so importing a backup over different data leaves a mix of both.
- **Very long pre-v5 entries.** Before v5.0 there was no length limit. An older entry longer than 200,000 characters (or with a Title over 500) still exports, but the backup is refused on import until the entry is shortened and exported again.
- **The disguise is not complete.** Switching the app icon may close the app (it is locked again when reopened). The package name, the system Settings > Apps entry and the uninstall dialog still say Digital Diary.
- **Upgrading from v4.0 removes a home-screen shortcut once.** The launcher entry moved from `.LockScreenActivity` to the `.LauncherDefault` alias, so a shortcut made with v4.0 may disappear; the app-list entry is unaffected.
- **Search highlights only within the preview.** Search finds a word anywhere in an entry, but the snippet and its highlight come from the first 300 characters; a match further in shows the start of the entry without a highlight.
- **Old backups with `==>>` in the text.** In the v1.0 format a text containing `==>>` is ambiguous; such files usually fail validation and import nothing.
- **Entry dates are not tied to their month.** The editor accepts any date and the entry stays in the month it was written in (its card then shows the full date). Changing a month's month or year does not change its entries' dates.
- **Not everything is screen-protected.** Toasts and the system file picker belong to Android, not to the app, so `FLAG_SECURE` does not cover them.
- **Dictation's permission dialogs close on rotation.** Every other confirmation survives rotation since v5.0.
- **Dependencies pinned for minSdk 21.** appcompat 1.7.1, Room 2.7.2, fragment 1.8.9, Navigation 2.9.8 and lifecycle 2.9.0 are the newest versions that support API 21; newer ones need minSdk 23. Lint lists them as outdated.
- **targetSdk 34.** It is kept below 35 to avoid API 35's forced edge-to-edge layout. Lint warns about it (`OldTargetApi`), and Google Play requires newer target levels for new releases.
- **Deprecated APIs.** With `-Xlint:deprecation`, javac reports 12 warnings: `overridePendingTransition`, `Window.setStatusBarColor` / `setNavigationBarColor`, `SOFT_INPUT_ADJUST_RESIZE`, `AccessibilityNodeInfoCompat.setBoundsInParent` (in `PinPadView`) and the `ActivityManager.TaskDescription` constructors (in `LauncherAliases`).
- **Release builds are not signed** (no signing configuration).

## Changelog

### v5.0 (versionCode 5): writing, discover, protect, safer data

Writing:
- **Drafts.** The editor autosaves a private draft (1.5 s after a change, and when the app stops or locks) and offers to restore it after a crash, a kill or a lockout; the month screen shows an "Unsaved draft" card with Continue. Drafts live in the database only, are never backed up, and are deleted with their entry, their month and by Delete all data.
- **Save waits for the database.** The editor closes only after the write succeeded; a failure keeps the text with Retry, and an entry or month deleted meanwhile is reported (an entry can be saved as new).
- **Favourites and mood.** A star and an optional mood (Awful, Bad, Okay, Good, Great) per entry, set in the editor (the star also in the entry view) and shown on the cards and in the entry view.
- **Word count and reading time** in the editor and the entry view; a **writing prompts** chip on an empty entry.
- **#hashtags** in an entry show as chips in the entry view; tapping one searches for it.
- **Length limits:** 500 characters for a Title, 200,000 for an entry.
- **Private keyboard:** entry fields ask the keyboard not to learn (`flagNoPersonalizedLearning`), on by default.

Discover:
- **Search** across titles and text with Favourites, Mood and Year filters and highlighted matches.
- **Calendar** of a month with the days you wrote on; write an entry for any day.
- **On this day** card on the home screen.
- **Statistics:** totals, streaks, most active weekday, entries per month, moods.
- **Undo for deleting a month**, on the home screen and the month screen.
- **Locale-aware dates** (`DateLabels` uses the device's best pattern for each format).

Protect:
- **Lock now** on the home toolbar and in Settings.
- **Privacy cover:** the diary is hidden while the app is stopped or locked, and on Android 13+ no Recents snapshot is kept. On Android 12+ the stealth lock screen's system splash is black with no icon.
- **Disguised app icon and name** (Notes, Calculator, Weather) through launcher activity aliases; the lock screen itself is no longer exported.
- **Backup reminder** inside the app (never a notification) and the last backup date in Settings.
- Settings regrouped: Security, Privacy, Backup, Appearance, Data, About.

Data and backup:
- **Database schema v2** (Room, `MIGRATION_1_2`): `created_at`, `updated_at`, `favorite` and `mood` columns, an index on `group`, and an `entry_draft` table. Existing entries are kept; schemas are exported to `app/schemas/` and the migration is tested.
- **Backup payload v2:** four new columns (`created_at`, `updated_at`, `favorite`, `mood`). v2.0-v4.0 backups and v1.0 `==>>` files still import.
- **Import merges months** with the ones you already have, and gives entries whose month is missing a month again.
- **Import checks** lengths and real dates and refuses the whole file, naming the entry's date.
- **Delete all data** deletes drafts too, then checkpoints the write-ahead log and runs `VACUUM`; with `PRAGMA secure_delete` on, no deleted text is left in the database files. The counts it shows include every stored entry, and are taken before the PIN and again before the final confirmation.
- Lists, search and statistics read a 300-character preview or no text at all, so one huge entry can no longer break a list.
- opencsv removed: `DiaryBackup` reads and writes RFC 4180 CSV itself (same bytes as before).
- Release builds use R8 (`minifyEnabled`, `shrinkResources`) and strip `Log.v/d/i`; the release APK went from about 7.1 MB to about 2.5 MB.

Bug fixes:
- Five wrong PINs on the lock screen shown over an open diary closed the whole app and lost the entry being written; now the app only goes to the background (the lockout still applies).
- Database writes had no error handling: a failed write (for example a full disk) crashed the app and lost the text. Writes now report success or failure.
- Importing a backup with a month you already had created a second, unmergeable card for it.
- A backup row with an empty month id passed validation and then crashed the import.
- One very long entry could make its month and every export fail.
- Imported entries whose month was missing were hidden but still counted and exported.
- Import accepted impossible dates such as 31 February.
- Double-tapping Create in the month sheet could create two months.
- Saving an entry whose entry or month had been deleted meanwhile silently did nothing.
- Entries on the same day could change order after Undo or an import (now ordered by creation time, then insertion order).
- The export message counted months as items; it now counts entries.
- Confirmation dialogs (delete, discard, delete all, change app icon, restore draft) now survive rotation.

Tests: 267 JVM tests in 24 classes, all passing, and 45 instrumented tests in 10 classes (DAO, repository, migration 1 to 2, screens, dialogs, launcher aliases). Lint: 0 errors.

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
