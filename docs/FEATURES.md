# Features

Everything Digital Diary 5.0 does, by area. For what changed in each version see [CHANGELOG.md](../CHANGELOG.md).

## PIN lock

- **First-run setup.** On first launch the app walks you through: a welcome screen that explains the hidden lock screen, choosing a PIN (5 to 12 digits from 1 to 6, no simple patterns such as 11111 or 12345), confirming it, an optional practice run on the lock screen with its zones outlined, and a security question with an answer.
- **Stealth lock screen.** The lock screen is completely black with nothing visible. Tap your PIN on six invisible zones (1 and 2 in the top corners, 3 and 4 at the middle of the left and right edges, 5 and 6 in the bottom corners), then tap the strip down the middle to unlock. On Android 12 and newer the system splash screen is black too, so the app icon does not flash before it.
- **Wrong guesses.** A wrong PIN shows "Incorrect PIN". From the second wrong PIN in a row the message also reminds you how to reset a forgotten PIN. From the fifth wrong attempt in a row the app makes you wait before the next try (30 seconds, growing to 60 minutes). The wait survives restarting the app or the phone. On a cold start the app closes itself; on the lock screen shown over an open diary it only goes to the background, so an entry you were writing is kept.
- **Re-lock.** Leaving the app (Home, switching apps, screen off) locks it. When you come back, the lock screen appears on top of the screen you were on, and the right PIN takes you back there. Nothing of the diary shows before the lock screen covers it.
- **Lock now.** The lock icon on the home screen (or Settings > Lock now) locks the diary straight away.
- **Forgot PIN.** With no digits typed, hold the middle strip for 2 seconds. Answer your security question, then enter a new PIN twice. Answers ignore case, spaces and punctuation. Wrong answers have their own, stricter waits (up to 24 hours).
- **Change PIN / Change security question** in Settings (both ask for the current PIN).
- **Screen protection.** Diary screens, sheets and dialogs are hidden from screenshots, screen recordings and the Recents thumbnail.
- **Disguised app icon.** Settings > App icon lets the app appear in your app list as "Notes", "Calculator" or "Weather" instead of Digital Diary. The launcher may take a moment to update, and home-screen shortcuts to the app may disappear (add it again from the app list).

## Months and entries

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

## Search, calendar and statistics

All computed on the device.

- **Search** (magnifier on the home screen) looks through titles and text as you type. Filters narrow it to favourites, a mood or a year. Each result shows the date, the title and a snippet with the match highlighted.
- **Calendar** shows a month at a glance with the days you wrote on marked; ‹ › and Today change the month, and tapping the title picks a month and year. Tap a day to read its entries or to write one for that day (creating the month if your diary doesn't have it yet).
- **Statistics** (⋮ > Statistics): entries, approximate words, entries this year, favourites, your current and longest streak (days in a row with an entry), your most active weekday, entries per month of this year and your moods.

## Settings

The gear icon on the home screen.

- **Security:** Change PIN, Change security question, Lock now, Private keyboard.
- **Privacy:** App icon (Digital Diary, Notes, Calculator or Weather).
- **Reminders:** **Daily writing reminder** (off by default) sends a notification, "Time to write", every day at the **Reminder time** you pick (9:00 PM unless you change it). With **Skip days I wrote** (on by default) there is no reminder on a day that already has an entry dated today. Tapping the notification opens the lock screen. The notification never contains diary text. On Android 13 and newer, switching the reminder on asks for permission to send notifications; if notifications are blocked, the app says so and offers a shortcut to the notification settings. The reminder comes back by itself after the phone restarts.
- **Backup:** Export backup (its summary shows when you last exported: never, today, yesterday or N days ago), Import backup (see below), **Backup reminder**: Off, 7, 14, 30 (default) or 90 days. When your last backup is older than that, the home screen shows a message with an **Export** button, at most once a day and only while the diary is unlocked; it is never a notification.
- **Appearance:** Theme: System default, Light or Dark. **Colour theme:** a sheet with a preview of each palette: Indigo (default), Wallpaper (your wallpaper's colours, Android 12+), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine and Dracula. Every palette has a light and a dark version and works with any Theme setting. The lock screen stays black whatever you choose.
- **Data:** Delete all data. Asks for your PIN, then shows how many months and entries will be deleted (every stored entry is counted), with an **Export first** button. After deleting, the app compacts its database so the deleted text is not left behind in its files.
- **About:** app name and version.

## Encrypted backups

- **Export backup** asks for a backup password (at least 8 characters; 12 or more is recommended), then opens the system "save" picker with the suggested name `DigitalDiary-yyyy-MM-dd.ddbackup`. The file is encrypted, written, then read back and checked; if the check fails it is deleted. The message reads "Backup saved (N entries)". The backup password is separate from your PIN and cannot be recovered. Favourites, moods and creation times are backed up; drafts are not.
- **Import backup** opens the system file picker. An encrypted backup asks for its password ("Wrong password." keeps the prompt open). Import only adds entries you do not have yet and never changes existing ones. A month you already have is not created twice: the backup's entries are added to your existing month. Entries whose month is missing from the backup get their month back. The result reads "Imported: N added, M already present", plus "Months merged with yours: K" when that happened.
- **Safer imports.** A backup with an impossible date (like 31 February) or an entry longer than the app allows (500 characters for a title, 200,000 for an entry) is refused with a message that names the date; nothing is imported.
- Unencrypted backups made by older versions of the app (`diary.csv`) can still be imported, after a confirmation that they are not encrypted. Backups made by v3.0 and v4.0 import as before.

## Permissions and privacy

The app asks for two permissions, each only when you use the feature: the microphone (`RECORD_AUDIO`), the first time you tap the mic for dictation, and notifications (`POST_NOTIFICATIONS`, Android 13+), when you switch on the daily writing reminder. It also declares permissions that need no prompt, for the reminder only: exact alarms (`USE_EXACT_ALARM`, or `SCHEDULE_EXACT_ALARM` on Android 12) so it arrives at the chosen minute, and `RECEIVE_BOOT_COMPLETED` to set it again after a restart. It has no internet permission, no storage access, and no accounts or sync; search, the calendar and statistics run on the device. Android cloud backup and device-to-device transfer are turned off, so use **Export backup** to move your diary to another phone.
