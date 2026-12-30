# Known issues and limitations

What Digital Diary 6.1 does not do, or does not do well, and why. Security limits are explained in more depth in [SECURITY.md](SECURITY.md).

- **The database is not encrypted.** The PIN protects the app's screens, not the files. Someone with root access, a forensic copy of an unlocked phone, or a debuggable build and `adb` can read the Room database (entries, unsaved drafts and the trash) and the PIN preferences directly. See [docs/SECURITY.md](SECURITY.md#1-threat-model).
- **Small PIN keyspace.** Only the digits 1 to 6 exist, so a 5-digit PIN has 7,776 combinations. The persisted lockout is what slows guessing down. Someone with root can reset the lockout counters.
- **No way back without the PIN and the answer.** If you forget both, the diary cannot be opened; clearing the app's data deletes the diary too. A lost backup password cannot be recovered either.
- **Import only adds.** An entry that is both in the diary and in the backup keeps its current version, so importing a backup over different data leaves a mix of both.
- **Very long pre-v5 entries.** Before v5.0 there was no length limit. An older entry longer than 200,000 characters (or with a Title over 500) still exports, but the backup is refused on import until the entry is shortened and exported again.
- **The disguise is not complete.** Switching the app icon may close the app (it is locked again when reopened). The package name, the system Settings > Apps entry, the uninstall dialog and the daily writing reminder's notification header still say Digital Diary (Settings points this out when both are on).
- **Upgrading from v4.0 removes a home-screen shortcut once.** The launcher entry moved from `.LockScreenActivity` to the `.LauncherDefault` alias, so a shortcut made with v4.0 may disappear; the app-list entry is unaffected.
- **Old backups with `==>>` in the text.** In the v1.0 format a text containing `==>>` is ambiguous; such files usually fail validation and import nothing.
- **Old entries can be in another month than their date.** Before v6.0 an entry stayed in the month it was written in. Such an entry stays there (its card shows the full date) until you save it with a date in another month. Saving a month as PDF or text has the entries of its list, until you choose other dates; everything else ("Filter this month", any chosen dates) goes by date. Changing a month's month or year does not change its entries' dates.
- **Not everything is screen-protected.** Toasts and the system file picker belong to Android, not to the app, so `FLAG_SECURE` does not cover them.
- **Dictation's permission dialogs close on rotation.** Every other confirmation survives rotation since v5.0.
- **Dependencies pinned for minSdk 21.** appcompat 1.7.1, Room 2.7.2, fragment 1.8.9, Navigation 2.9.8 and lifecycle 2.9.0 are the newest versions that support API 21; newer ones need minSdk 23. Lint lists them as outdated.
- **targetSdk 34.** It is kept below 35 to avoid API 35's forced edge-to-edge layout. Lint warns about it (`OldTargetApi`), and Google Play requires newer target levels for new releases.
- **Deprecated APIs.** With `-Xlint:deprecation`, javac reports 12 warnings: `overridePendingTransition`, `Window.setStatusBarColor` / `setNavigationBarColor`, `SOFT_INPUT_ADJUST_RESIZE`, `AccessibilityNodeInfoCompat.setBoundsInParent` (in `PinPadView`) and the `ActivityManager.TaskDescription` constructors (in `LauncherAliases`).
- **Release builds are not signed** (no signing configuration).
- **The writing reminder depends on Android.** Battery savers on some phones stop or delay alarms for apps that are not opened often; opening the app sets the reminder again. If notifications or exact alarms are turned off for the app, the reminder is not shown (Settings says when notifications are off) or may come up to an hour late. "Skip days I wrote" looks at entry dates, so an entry written today but dated another day does not count.
- **`USE_EXACT_ALARM` and Google Play.** The reminder uses `USE_EXACT_ALARM`, which Google Play allows only for alarm, calendar and reminder apps. The app is not on Play; publishing it there would need this reviewed.
- **Deleted entries stay on the phone for 30 days.** To remove them at once, empty the trash or use Delete all data.
- **The automatic backup depends on Android too.** Battery savers can delay it; a backup that is due is made the next time the app is opened. It saves to one folder, normally on the same phone, so it does not help if the phone is lost unless you copy a file elsewhere. Its password is stored on the phone, encrypted with a key in the Android Keystore, so that backups can run without you.
- **After reinstalling, old automatic backups are not cleaned up.** The app deletes only files it remembers making, so files from before a reinstall stay until you delete them.
- **PDF and text files are not encrypted** and can't be imported again.
- **Accents count in tags.** "café" and "cafe" are two tags, although a search for one finds the other.
- **Words of this period** knows only the common words of English and Hindi (in Devanagari and in Roman letters). In other languages, hide the ones you don't want to see.
- **Search and statistics read the whole diary into memory.** That is quick for thousands of entries; a diary of many tens of thousands would get slower.
