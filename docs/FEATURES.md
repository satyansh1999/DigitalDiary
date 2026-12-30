# Features

Everything Digital Diary 6.1 does, by area. For what changed in each version see [CHANGELOG.md](../CHANGELOG.md).

## PIN lock

- **First-run setup.** On first launch the app walks you through: a welcome screen that explains the hidden lock screen, choosing a PIN (5 to 12 digits from 1 to 6, no simple patterns such as 11111 or 12345), confirming it, an optional practice run on the lock screen with its zones outlined, and a security question with an answer.
- **Stealth lock screen.** The lock screen is completely black with nothing visible. Tap your PIN on six invisible zones (1 and 2 in the top corners, 3 and 4 at the middle of the left and right edges, 5 and 6 in the bottom corners), then tap the strip down the middle to unlock. On Android 12 and newer the system splash screen is black too, so the app icon does not flash before it.
- **Wrong guesses.** A wrong PIN shows "Incorrect PIN". From the second wrong PIN in a row the message also reminds you how to reset a forgotten PIN. From the fifth wrong attempt in a row the app makes you wait before the next try (30 seconds, growing to 60 minutes). The wait survives restarting the app or the phone. On a cold start the app closes itself; on the lock screen shown over an open diary it only goes to the background, so an entry you were writing is kept.
- **Re-lock.** Leaving the app (Home, switching apps, screen off) locks it. When you come back, the lock screen appears on top of the screen you were on, and the right PIN takes you back there. Nothing of the diary shows before the lock screen covers it.
- **Lock now.** The lock icon at the top of the home screen (or Settings > Lock now) locks the diary straight away.
- **Forgot PIN.** With no digits typed, hold the middle strip for 2 seconds. Answer your security question, then enter a new PIN twice. Answers ignore case, spaces and punctuation. Wrong answers have their own, stricter waits (up to 24 hours).
- **Change PIN / Change security question** in Settings (both ask for the current PIN).
- **Screen protection.** Diary screens, sheets and dialogs are hidden from screenshots, screen recordings and the Recents thumbnail.
- **Disguised app icon.** Settings > App icon lets the app appear in your app list as "Notes", "Calculator" or "Weather" instead of Digital Diary. The launcher may take a moment to update, and home-screen shortcuts to the app may disappear (add it again from the app list).

## Home

- **Top row.** A search field (opens Search with the keyboard up), Lock now and Settings. It stays while the list scrolls.
- **Calendar and Statistics** cards show how many days you wrote this month and your current streak ("Streak 4").
- **Write** opens today's entry: the unsaved one if there is one, else today's latest entry, else an empty one. Hold it to choose another day. For a second entry on the same day use **New entry for today** in the editor's ⋮ menu, or the calendar.
- **Unsaved entries.** A line names the day of an entry you never saved, with **Continue**. If there are several it opens a list. Hold the line to discard it. The line never shows diary text.
- **Look back.** A small grey line for entries from today's date in earlier years ("On this day, 2"), else from this week in earlier years (three days either side), else just "Look back" for a random one. It opens a sheet with all three, each entry on a card that opens it; the random entry has a button for another one and avoids the last ten.
- **Years.** Months are grouped by year with the number of entries. Tap a year to open or close it; the latest is open at first and your choice is remembered. Hold a year for **Save as PDF or text** and **Statistics of 2025**. The + on the latest year opens **New month**: a year (arrows or typing) and a grid of twelve months. You rarely need it, because a month appears by itself when you save an entry in it.
- **A month's ⋮ menu** (or a long press): **Filter this month** (opens Search with the month set), **Save as PDF or text**, **Change month**, **Delete month**. Deleting says how many entries move to the trash and can be undone.

## Months and entries

- **Month screen.** The month's entries, oldest first; the current month opens at its latest entry. Each card shows the day and weekday, the Title ("Untitled" if empty), a star for favourites, the mood and the first lines of the text. **New entry** (or **Write first entry** on an empty month) opens the editor. Swipe an entry left or right, or long-press it and pick Delete, to delete it with **Undo**. The ⋮ menu is the same as on the home screen.
- **Reading an entry.** The full date, Title, mood, word count and reading time, the tags, and the text (Title and text can be selected and copied). **Swipe** left for the next entry and right for the one before; the bar at the bottom shows their dates and does the same. Opened from a search, swiping stays within what was found. Tapping a tag shows every entry that has it. The toolbar has a star, Edit and, in the ⋮ menu, Delete (with Undo).
- **Writing an entry.** The editor has a date button (opens a calendar), an optional mood (five faces, Awful to Great; tap the selected one again to clear it), a Title field and the text, with a favourite star and Save (✓) in the toolbar. A word count shows as you write. A new entry in the current month starts on today's date, in another month on the 1st. A new entry with no Title, text, mood, star or tag is not saved. Titles can have up to 500 characters and entries up to 200,000.
- **Leaving with changes** asks what to do: **Save**, **Discard** or **Keep editing**.
- **An entry moves to the month of its date** when you save it with a date in another month. The month is created if your diary doesn't have it.
- **Tags.** The **Tags** button at the bottom of the editor opens a sheet to add tags, also with spaces ("summer trip"), and offers the ones you used recently. A #word in the text is a tag too; nothing is changed in your text. Capitals don't matter: "Travel" and "#travel" are one tag. A tag can have up to 50 characters.
- **Writing prompts.** When an entry is empty, a "Need inspiration?" chip offers a random prompt; **Use** puts it in the Title (or at the top of the text).
- **Drafts.** While you type, the editor keeps a private draft on the device (also when you leave the app or it locks). If the app is closed before you save, the home screen and the month show the unsaved entry with **Continue**, and opening the entry offers **Restore unsaved draft?**. Drafts are never backed up and are deleted once the entry is saved or discarded.
- **Saving.** The editor closes only when the entry is really saved. If saving fails, your text stays on screen (and in the draft) with a **Retry** button. If the entry was deleted meanwhile, you can save your text as a new entry.
- **Private keyboard.** The editor and the search field ask your keyboard not to learn from what you type (incognito mode in Gboard). On by default; Settings > Private keyboard turns it off. Some keyboards may ignore the request.
- **Dictation (Android 13+).** Tap the microphone button next to the date to dictate instead of typing, and tap it again to stop. Your phone's own on-device speech recogniser does the work, so it works offline and audio never leaves the phone and is never stored. Live text appears above the entry, and each finished phrase goes in at the cursor of the Title or text, with spacing and capitals handled for you. Nothing is saved until you tap Save. The first time, the app asks for the **microphone permission**; if you have turned it off for good, it offers to open the app's settings page. If the offline speech pack for your phone's language isn't installed, the app says so and offers to download it. The button is hidden on Android 12 and older and on phones without an on-device recogniser.
- **Dates** follow your phone's language and region (for example "Sunday, December 20, 2026" in the US, "Sunday 20 December 2026" in the UK).

## Search, calendar and statistics

All computed on the device.

- **Search** looks through titles and text as you type, ignoring capitals and accents ("cafe" finds "Café"). Before you type anything it shows your 20 latest entries. Each result shows the date, star, mood, title, the text around the match with the match highlighted, and the tags.
- **Filters** in Search: **Dates** (this month, this year, any year, or your own dates), **Tags** (any of these, all of these, or no tags), **Mood** (several at once, also "No mood") and **Favourites**. A filter in use shows its value with a ✕; **Clear all** removes them all. **Save as PDF or text** in the ⋮ menu saves what was found.
- **Calendar, Month** shows each date on a circle in the colour of its mood (of the latest entry that has one), or in an outline if you wrote without a mood. Today has a ring, and a legend under the month names the five colours. Swipe or use the arrows to change the month; tap the title to choose one. Tap a day to read its entry, or to see the list with the mood of each entry if there are several or none. Hold a day to add another entry.
- **Calendar, Year** shows twelve small months with a dot for each day: in the colour of its mood, an outline without a mood, faint if you wrote nothing. Tap a month to open it.
- **Statistics** for a **Week**, **Month**, **Year**, **All** or your **Own dates**, with arrows to go back and forward:
  - Entries, words, favourites, longest streak, current streak (days in a row with an entry) and the **longest silence**, which opens the entries before and after it. Streaks and silences are cut at the edges of the period ("part of 11 days").
  - **Year by year:** entries in each year. For a week or month it compares the same dates in every year.
  - **Average entry length** over time, in words.
  - **Moods** and **weekdays**.
  - **Words of this period:** words that are clearly more common here than in the rest of your diary. It needs 5 entries in the period and 20 in the diary. Very common English and Hindi words are left out; hold a word to hide it. For the whole diary it shows the most used words.
  - **Tags over time:** the five most used tags; **All tags** lists the rest.
  - Tap a number, mood, word, tag or bar to **see the entries** behind it in Search.
  - The icon at the top right hides cards and changes their order.

## Save as PDF or text

In the ⋮ menu of a month, on a long press of a year, in Search for whatever was found (a tag, for example), and in **Settings > Backup**.

- **Dates.** Choose **From** and **To**, or tap **This month**, **Last 3 months** (this month and the two before), **This year** or **Whole diary**. From a month or a year its dates are already filled in. From a search only what was found is saved, and the widest choice is **All dates**. The sheet shows how many entries that is.
- **PDF** is laid out like a journal: a heading for each month with its number of entries, the day in the margin, the title, one line with mood, favourite and tags, and the whole text. Each month begins on a new page. An entry that doesn't fit on the rest of a page begins on the next one; only an entry longer than a page is divided. Each page has the dates and its number. **Cover and contents** adds a first page and a list of the months with their pages.
- **Text** is a plain file with the same month headings.

Then you choose where to save. The app warns you first: unlike a backup, anyone who gets this file can read it. Entries are in order, oldest first. The file can't be imported again; use a backup for that.

## Trash

A deleted entry, or the entries of a deleted month, stay in **Settings > Data > Trash** for 30 days; after that they are deleted for good the next time you open the app. Each shows how many days are left. **Restore** puts an entry back exactly as it was and creates its month again if it is gone. You can also delete one for good or empty the trash. Trashed entries are not in backups, searches or statistics. Importing a backup that contains a trashed entry brings it back as it was when you deleted it, even if the backup has an older version.

## Settings

The gear icon on the home screen.

- **Security:** Change PIN, Change security question, Lock now, Private keyboard.
- **Privacy:** App icon (Digital Diary, Notes, Calculator or Weather).
- **Reminders:** **Daily writing reminder** (off by default) sends a notification, "Time to write", every day at the **Reminder time** you pick (9:00 PM unless you change it). With **Skip days I wrote** (on by default) there is no reminder on a day that already has an entry dated today. Tapping the notification opens today's entry after your PIN. The notification never contains diary text. On Android 13 and newer, switching the reminder on asks for permission to send notifications; if notifications are blocked, the app says so and offers a shortcut to the notification settings. The reminder comes back by itself after the phone restarts.
- **Backup:** Export backup (its summary shows when you last exported: never, today, yesterday or N days ago), Import backup (see below), [Save as PDF or text](#save-as-pdf-or-text), **Backup reminder**: Off, 7, 14, 30 (default) or 90 days. When your last backup is older than that, the home screen shows a message with an **Export** button, at most once a day and only while the diary is unlocked; it is never a notification. It isn't needed, and isn't shown, while the automatic backup is on.
- **Appearance:** Theme: System default, Light or Dark. **Colour theme:** a sheet with a preview of each palette: Indigo (default), Wallpaper (your wallpaper's colours, Android 12+), Nord, Solarized, Gruvbox, Catppuccin, Rosé Pine and Dracula. Every palette has a light and a dark version and works with any Theme setting. The lock screen stays black whatever you choose.
- **Data:** [Automatic backup](#automatic-backup), [Trash](#trash) and **Delete all data**. Delete all data asks for your PIN, then lists how many months, entries, trashed entries and unsaved drafts will be deleted for good, with an **Export first** button. After deleting, the app compacts its database so the deleted text is not left behind in its files. The words you hid in the statistics are forgotten too. Files in your automatic backup folder are not deleted.
- **About:** app name and version.

## Encrypted backups

- **Export backup** asks for a backup password (at least 8 characters; 12 or more is recommended), then opens the system "save" picker with the suggested name `DigitalDiary-yyyy-MM-dd.ddbackup`. The file is encrypted, written, then read back and checked; if the check fails it is deleted. The message reads "Backup saved (N entries)". The backup password is separate from your PIN and cannot be recovered. Tags, favourites, moods and creation times are backed up; drafts and the trash are not.
- **Import backup** opens the system file picker. An encrypted backup asks for its password ("Wrong password." keeps the prompt open). Import only adds entries you do not have yet and never changes existing ones. A month you already have is not created twice: the backup's entries are added to your existing month. Entries whose month is missing from the backup get their month back. The result reads "Imported: N added, M already present", plus "Months merged with yours: K" when that happened.
- **Safer imports.** A backup with an impossible date (like 31 February) or an entry longer than the app allows (500 characters for a title, 200,000 for an entry) is refused with a message that names the date; nothing is imported.
- Unencrypted backups made by older versions of the app (`diary.csv`) can still be imported, after a confirmation that they are not encrypted. Backups made by every version since v3.0 import as before.

## Automatic backup

**Settings > Data > Automatic backup** saves an encrypted backup to a folder on your phone without asking each time. It is off until you turn it on, and needs Android 6 or newer.

- Turning it on asks for a folder and a backup password, and makes the first backup at once. You need that password to import the files on this or another phone, so write it down.
- It runs **daily, weekly (the default) or monthly**. Android decides the exact time and may delay it; if a backup is due when you open the app, it is made then. **Back up now** makes one at any time.
- Each file is read back and checked before it counts. The **newest 5** are kept. The app deletes only files that it made this way, never your exports or anything else in the folder.
- An empty diary is not backed up, so it can't push out the backups of a full one.
- If a backup fails, for example because the folder is gone or the storage is full, the home screen tells you after you unlock the app, and the Automatic backup page says what to do.
- Turning it off or changing the password asks for your PIN. The files stay where they are.

The files are on your phone. Copy one somewhere else now and then, in case you lose the phone.

## Permissions and privacy

The app asks for two permissions, each only when you use the feature: the microphone (`RECORD_AUDIO`), the first time you tap the mic for dictation, and notifications (`POST_NOTIFICATIONS`, Android 13+), when you switch on the daily writing reminder. It also declares permissions that need no prompt. For the reminder: exact alarms (`USE_EXACT_ALARM`, or `SCHEDULE_EXACT_ALARM` on Android 12) so it arrives at the chosen minute, and `RECEIVE_BOOT_COMPLETED` to set it again after a restart. The library that runs the automatic backup in the background adds `WAKE_LOCK`, `ACCESS_NETWORK_STATE` (it can tell whether there is a network, not use it) and `FOREGROUND_SERVICE`. It has no internet permission, no storage access, and no accounts or sync; search, the calendar and statistics run on the device. Android cloud backup and device-to-device transfer are turned off, so use a backup to move your diary to another phone.
