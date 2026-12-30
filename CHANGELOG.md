# Changelog

Versions of Digital Diary, newest first. `versionCode` is the number Android uses to order installs.

## v6.1 (versionCode 8): new mood calendar, export of any dates, journal-style PDF

Installs over v6.0 and older and keeps all entries. The database and the backup format are those of v6.0.

- **Calendar, Year** shows twelve small months on one screen, with a dot in the colour of each day's mood. Tap a month to open it; the day under your finger is no longer marked.
- **Calendar, Month** shows the date on a circle in the colour of the mood; the separate faces are gone. The same five colours are used everywhere and in every theme, with a legend of faces and names. The list of a day names the mood of each entry.
- **Save as PDF or text** takes any dates: From and To, or This month, Last 3 months, This year and Whole diary. It shows how many entries that is. It can also be opened from Settings > Backup.
- **The PDF looks like a journal:** month headings with the number of entries, the day in the margin, mood, favourite and tags on one line, and page numbers with the dates. Each month begins on a new page, and an entry that doesn't fit on the rest of a page begins on the next one. A cover and a list of contents are optional. The text file has the same month headings.
- **Look back** on the home screen is a small grey line without a card. A random entry is now simply called "Look back". In its sheet each entry is a card with its title, the beginning of its text, its mood and an arrow.
- **Tags on the reading screen** are smaller: soft pills in a quiet colour of the theme, without an outline.

Tests: 440 JVM tests in 43 classes and 57 instrumented tests in 12 classes. Lint: 0 errors.

## v6.0 (versionCode 7): tags, swiping, new home, statistics for any period, automatic backup

Installs over v5.x and keeps all entries. Backups of every older version can still be imported. A backup made with v6.0 can't be imported into v5.1 or older.

Writing and reading:
- **Tags.** Add tags to an entry with the Tags button; #words in the text count as tags too.
- **Swipe between entries** on the reading screen, through the whole diary or through what a search found.
- **Write** opens today's entry; hold it for another day.
- Leaving the editor with changes offers **Save** besides Discard and Keep editing.
- **An entry moves to the month of its date** when it is saved, and months are created when they are needed.
- **Unsaved entries** show on the home screen.
- **Trash:** deleted entries can be restored for 30 days.
- The writing reminder opens today's entry after the PIN.

Finding things:
- **Home** has a search field at the top, cards for the calendar and statistics, years that open and close, and one line for looking back: this day, this week in earlier years, or a random entry. The current month opens at its latest entry.
- **Search** ignores accents, starts with the latest entries, shows the text around the match, and filters by dates, tags (any, all or none), several moods, no mood and favourites.
- **Calendar** shows moods, has a year view, changes month with a swipe, and adds another entry with a long press.
- **Statistics** for a week, month, year, all or your own dates: year by year, entry length, longest silence, words of the period, tags over time. Tap a figure to see its entries; hide and reorder the cards.

Backup and export:
- **Automatic backup** to a folder you choose: encrypted, every day, week or month, keeping the newest five.
- **Save as PDF or text:** a month, a year, or what a search found.

Under the hood:
- New app icon, "Emerald page". The disguised icons are unchanged.
- **Database schema v3** (`MIGRATION_2_3`): a `tags` column for entries and drafts, and a `trash_table`. No existing row is changed.
- **Backup payload v3:** one more column, `tags`. The encryption is unchanged.
- Drafts are kept per entry, not per month, so several new entries can be unsaved at once.
- Search and statistics work on the loaded diary instead of SQL queries, which is what makes accents, tags and whole words possible.
- New dependency: AndroidX WorkManager, for the automatic backup. It adds the permissions `WAKE_LOCK`, `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE`; there is still no `INTERNET` permission.

Bug fixes:
- Leaving the app while an entry was being saved could leave a draft of the saved entry behind.
- Delete all data said that everything was deleted even if deleting failed.
- On Android 10 and newer, the reminder to export a backup did not appear when returning to the open app.

Tests: 429 JVM tests in 42 classes and 53 instrumented tests in 11 classes, all passing. Lint: 0 errors.

## v5.1 (versionCode 6): daily writing reminder

- **Daily writing reminder.** Settings > Reminders can send a notification every day at a time you choose (9:00 PM by default), skipping days that already have an entry dated today unless you turn that off. Off by default. The notification's text is fixed and never contains diary text; tapping it opens the lock screen. It uses an exact alarm, comes back after a restart, an app update or a clock or time-zone change, and asks for the notification permission on Android 13+ only when you switch it on.
- New permissions for the reminder: `POST_NOTIFICATIONS` (asked for when you switch it on), `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM` (Android 12) and `RECEIVE_BOOT_COMPLETED`.
- Docs: the README is split into FEATURES, BUILDING, LIMITATIONS, MIGRATING and this changelog; the design notes in `docs/plans/` are removed.

Tests: 278 JVM tests in 25 classes (new `WritingReminderTest`), all passing, and 46 instrumented tests in 10 classes (a new DAO test); for v5.1 only the DAO and repository tests (26) were re-run, all passing. Lint: 0 errors.

## v5.0 (versionCode 5): writing, discover, protect, safer data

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

Tests: 268 JVM tests in 24 classes and 45 instrumented tests in 10 classes, all passing (DAO, repository, migration 1 to 2, screens, dialogs, launcher aliases). Lint: 0 errors.

## v4.0 (versionCode 4): colour themes and dictation

- **Colour themes.** Settings > Colour theme picks one of eight palettes: Indigo (the v3.0 look), Wallpaper (Material dynamic colour, Android 12+), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine and Dracula, each in light and dark, with text contrast checked against WCAG AA. The picker is a bottom sheet with a preview of each palette, and a choice applies at once. The stealth lock screen is unaffected.
- **Dictation.** A microphone button in the entry editor dictates into the Title or text with Android's on-device speech recogniser in a continuous session (Android 13+). No cloud recognition, no stored audio, and recognised text is never logged. Adds the `RECORD_AUDIO` permission, the app's first.
- The forgot-PIN gesture is hinted after the second wrong PIN in a row and on lockout.

## v3.0 (versionCode 3): new app ID, redesign, user PIN and encrypted backups

Rename and clean-up:
- New application ID and Java package `io.github.satyanshs.digitaldiary` (was `androidsamples.java.DigitalDiary`), so v3.0 installs as a new app; see [Migrating from the old app](docs/MIGRATING.md). App name "Digital Diary". Database file renamed to `digital_diary.db`.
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

## v2.0 (versionCode 2): toolchain modernisation and bug fixes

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

## v1.0 (versionCode 1): original build, 2021-2022
- November 2021: month folders, diary entries, passcode lock screen, colour scheme.
- July 2022: CSV export and import.
