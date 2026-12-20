# v5.0 WP-D: Protect and settings

Branch `v5-protect`. Security details are in `docs/SECURITY.md` (sections 4 and 8).

## What was built

| Item | Where | Summary |
|---|---|---|
| B1: lockout keeps unsaved work | `LockScreenActivity.lockOut` | Relock mode: `moveTaskToBack(true)` instead of `finishAffinity()`; the lock screen stays on top and the persisted lockout still applies. Launch mode (cold start, nothing underneath) still closes the task. |
| Lock now | `AppLock.lockNow`, `MainActivity.lockNow`, `menu_lock.xml`, Settings > Security | Lock icon on the home toolbar (home destination only, `orderInCategory` 900 so it moves to the overflow first) and a Settings item. Locks and shows the stealth lock screen on top; the PIN returns to the same screen. |
| Privacy cover (I3) | `MainActivity.onStart/onStop` | `main_root` invisible while stopped or locked; visible only after an unlocked `onStart`. `setRecentsScreenshotEnabled(false)` on Android 13+. Debug `Log.d` calls removed. |
| Stealth pad focus highlight | `LockScreenActivity` | `setDefaultFocusHighlightEnabled(false)` (API 26+): after a key event the black screen showed a grey overlay. |
| Backup reminder | `PrivacyPrefs.shouldShowBackupReminder`, `MainActivity.maybeShowBackupReminder`, Settings > Backup | Export summary "Last backup: never / today / yesterday / N days ago". "Backup reminder" list: Off / 7 / 14 / 30 / 90 days (default 30). Snackbar with "Export" on the home screen, only when unlocked, at most once a day, only if the diary has entries; never-backed-up diaries count from the first check. No notifications. |
| Private keyboard | Settings > Security switch, key `keyboard_learning_off` | Default on. WP-B applies it in the editor via `PrivacyPrefs`. |
| Disguised icon and name | `LauncherAliases`, manifest aliases, `mipmap*/ic_launcher_{notes,calculator,weather}`, `drawable/ic_launcher_*_foreground` | Settings > Privacy > App icon: Digital Diary (default), Notes, Calculator, Weather. Rotation-safe confirmation, then enable-new-then-disable-others with `DONT_KILL_APP`. Recents label/icon follow the alias. |
| Delete-all dialog | `DeleteAllDialogFragment` | The three-button "Delete all data?" confirmation is now a DialogFragment (survives rotation; secure window). |
| Settings grouping | `res/xml/settings.xml` | Security (Change PIN, Change security question, Lock now, Private keyboard), Privacy (App icon), Backup (Export + last backup, Import, Backup reminder), Appearance (unchanged), Data, About. New icons: `ic_lock`, `ic_keyboard`, `ic_apps`, `ic_schedule` (Material outlined paths, `?attr/colorControlNormal`). |

## User-facing text for the README

- **Lock now.** Tap the lock icon on the home screen (or Settings > Lock now) to lock the diary
  straight away.
- **Nothing shows before the lock screen.** When you come back to the app, the diary is hidden
  until you enter your PIN.
- **Too many wrong PINs no longer lose what you were writing.** The app just goes to the
  background until the wait is over.
- **Disguised app icon.** Settings > App icon lets the app appear in your app list as "Notes",
  "Calculator" or "Weather" instead of Digital Diary. The launcher may take a moment to update,
  and home-screen shortcuts to the app may disappear (add it again from the app list).
- **Backup reminder.** Settings shows when you last exported a backup. If you like, the app
  reminds you inside the app (never with a notification) when your last backup is older than 7,
  14, 30 or 90 days.
- **Private keyboard.** On by default: asks your keyboard not to learn from what you write. Some
  keyboards may ignore the request.

## For ARCHITECTURE

**Launcher aliases.** `LockScreenActivity` no longer has a launcher intent filter and is not
exported. The manifest declares four `<activity-alias>` entries targeting it (`LauncherDefault`,
enabled; `LauncherNotes`, `LauncherCalculator`, `LauncherWeather`, disabled). `LauncherAliases`
(enum `Option` mirrors the manifest) switches them with `setComponentEnabledSetting` and is the
source of truth for the current one (component state, mirrored in `PrivacyPrefs.launcher_alias`);
it also sets the Recents task description. Relock logic is unchanged: launching through any alias
on top of a running task still opens the lock screen in relock mode (`!isTaskRoot()`).

**MainActivity protection hooks.** Besides the relock check, `MainActivity` now owns the privacy
cover (content hidden in `onStop` and while locked), the home-only "Lock now" `MenuProvider`
(`menu_lock.xml`, re-prepared on destination change) and the backup reminder Snackbar (shown on
the home fragment's view through `NavHelper.snackbar`, driven by
`PrivacyPrefs.shouldShowBackupReminder` and the folder summaries' entry count).

## Integration notes

- **B6 switch-over (SettingsFragment, apply when WP-A's `countFolders`/`countEntries` land):**
  replace the `getFolderSummaries()` observer and `countData(...)` with fresh COUNT queries when
  the user taps Delete all (see the report for the exact diff).
- `MainActivity` counts entries for the reminder from `getFolderSummaries()`; with WP-A's API it
  can use `countEntries(cb)` instead (optional; behaviour is the same once B6 is fixed on import).
- Upgrade from v4.0: the launcher component changes from `.LockScreenActivity` to
  `.LauncherDefault`, so a v4.0 home-screen shortcut may disappear once.
