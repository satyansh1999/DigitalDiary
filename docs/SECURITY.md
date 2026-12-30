# Security and backups

This document covers the PIN lock, the "forgot PIN" security question, screen protection and the
encrypted backup format introduced in v3.0, plus the v5.0 protect features (Lock now, privacy
cover, disguised launcher icon, keyboard learning, backup reminder; section 8), how v5.0 handles
diary data on the device (drafts, trash, deletion, logs, imports; section 9), the v5.1 daily writing
reminder notification (section 10) and, since v6.0, the automatic backup (section 11) and PDF or text
files (section 12). Class names refer to
`app/src/main/java/io/github/satyanshs/digitaldiary/`.

## 1. Threat model

Digital Diary is an offline, single-user app. The aim is to keep diary entries private from
**people who get hold of the phone or of a backup file**, not from the device owner's own OS.

| Threat | Protection | Limits |
|---|---|---|
| Someone picks up the unlocked phone and opens the app | PIN lock (`LockScreenActivity`, `AppLock`). The app relocks whenever it leaves the foreground. | None within the app's own UI. |
| Someone tries to guess the PIN | 5–12 digits from 1–6 (at least 7,776 combinations), trivial patterns rejected (`PinRules`), persisted lockout (section 3). | A determined guesser with weeks of access can still try about 24 PINs a day. |
| Someone sees the screen or asks "what is this app?" | Stealth lock screen: all black, no visible controls, nothing happens until the PIN is checked; on Android 12+ its system splash is black with no icon (section 8). Optional disguised launcher icon and name ("Notes", "Calculator", "Weather"; section 8). Lock now. | It is obscurity, not security. The setup screens explain the zones, and TalkBack users get spoken labels (section 6). The disguise does not change the package name, the system Settings > Apps entry or the uninstall dialog. |
| Diary content flashes while the app comes back, before the lock screen covers it | Privacy cover: `MainActivity` hides its content when it stops and while locked; no Recents snapshot on Android 13+ (section 8). | — |
| The keyboard learns diary words (suggestions, cloud sync of a personal dictionary) | Entry fields ask for `flagNoPersonalizedLearning` (Settings > Private keyboard, on by default). | Only a request: keyboards may ignore it. |
| Screenshots, screen recording, Recents thumbnails, casting | `FLAG_SECURE` on every Activity window, bottom sheet and dialog the app creates (`SecureWindows`, `SecureBottomSheet`, `SecureDialogFragment`). | System UI the app does not own (toasts, the file picker) is not covered. Debug builds made with `-PallowScreenshots` turn it off. |
| A backup file leaks (cloud drive, shared Downloads folder, email) | Backups are encrypted with a separate backup password: AES-256-GCM, PBKDF2 at 600,000 iterations (section 5). | Security depends on the password. Only 8 characters are required; the UI recommends 12 or more. |
| The stored password of the automatic backup is read | Encrypted with a key that never leaves the Android Keystore; deleted when the automatic backup is turned off (section 11). | The app itself can decrypt it without the PIN, so root or code running as the app can too. |
| A PDF or text file of the diary is read by someone else | Made only on request, with a warning that it is not encrypted, at a place the user picks (section 12). | Not protected at all once it is written. |
| Android cloud backup, device-to-device transfer, `adb backup` | `allowBackup="false"`; `data_extraction_rules.xml` and `backup_descriptor.xml` exclude every domain. | — |
| Another app reads the diary | App-private storage only. No storage permissions; files are exchanged only through the Storage Access Framework picker the user drives. | — |
| Diary data leaves the device | No `INTERNET` permission, no analytics, accounts, cloud APIs or third-party services. Search, the calendar, look back, statistics, word counts and tags are computed on the device from the local database. No notification or widget shows diary content: the only notification is the optional daily writing reminder, whose text is fixed (section 10), and messages about backups are in-app Snackbars. | Files the user asks for leave the app by design: backups, also automatic ones (encrypted), and PDF or text files (not encrypted, section 12). |
| Unsaved text is lost, or lingers | The editor's draft (`entry_draft` table) is stored in the same app-private database as the entries, never in `SharedPreferences` or logs. Drafts are never backed up and are deleted on save, discard, entry or month delete, and Delete all data (section 9). | Same as the database: not encrypted at rest. |
| Deleted text can be recovered from the database files | `PRAGMA secure_delete = ON` zeroes deleted content; Delete all data also checkpoints the WAL, runs `VACUUM` and checkpoints again (section 9). | Deleted entries stay in the trash for 30 days or until the user deletes them there. Other deletes rely on `secure_delete`; older page images can stay in the `-wal` file until SQLite checkpoints it. Flash wear levelling below the file system is out of the app's reach. |
| Diary text ends up in logs | No diary text, titles, tags or recognised speech is ever logged. Release builds run R8, which strips `Log.v/d/i`; the only remaining log is a warning with an exception's class name (`ResultCallback.ignore()`). | `adb logcat` on a debug build shows what debug builds log (still no diary text). |
| A crafted or corrupt backup is imported | Size caps (64 MiB file, 256 MiB decompressed), strict UTF-8 and CSV parsing, length limits (500 / 200,000 chars) and real dates checked before anything is written; the whole file is refused on any bad row; existing rows are never overwritten (section 5). | A valid backup made from someone else's diary still imports (it only adds). |
| A notification gives the diary away | The daily writing reminder is off by default. Its text is fixed ("Time to write") and never comes from the diary; tapping it opens the lock screen, and the editor only after the PIN; the receiver that shows it is not exported (section 10). | When it is on, its presence and Android's header ("Digital Diary") show on the status bar and lock screen, even with a disguised icon; Settings says so. |
| Dictation leaks what is said | On-device recogniser only (`createOnDeviceSpeechRecognizer`), no cloud fallback and no `INTERNET` permission; no audio stored; recognised text never logged. `RECORD_AUDIO` is asked for only when the mic is first tapped. | The speech recogniser is a system component; the app trusts it like the keyboard. |

**Out of scope (not protected):**

- **The database is not encrypted at rest.** The Room database (entries, trash and unsaved drafts),
  `security_prefs.xml` and the words hidden in statistics (section 9) sit in app-private storage in plain form. Anyone with root, a forensic extraction of an unlocked
  device, or a debuggable build plus `adb run-as` can read entries directly. The PIN controls the
  UI only; it is not used to derive an encryption key.
- **Lockout counters can be reset by someone with root** (by editing `security_prefs.xml`).
  Clearing the app's data also resets them, but it deletes the diary along with them.
- **Malware with accessibility or root privileges** can observe input or read storage.
- **The security answer** is usually weaker than the PIN: it can be guessed or researched. This
  is why its lockout is much stricter (section 3).

## 2. Credential storage

Both the PIN and the security answer are stored as salted PBKDF2 hashes by `CredentialHasher`,
in the private SharedPreferences file `security_prefs` (written with `commit()`, not `apply()`).

| Key | Contents |
|---|---|
| `pin.record` | Hash of the PIN |
| `answer.question` | Security question text, stored in plain form because it must be shown back to the user (max 200 characters) |
| `answer.record` | Hash of the normalised answer |
| `pin.fails`, `pin.lastFail`, `pin.bootRef` | PIN lockout counter (section 3) |
| `answer.fails`, `answer.lastFail`, `answer.bootRef` | Answer lockout counter |

**Record format:** `v1:pbkdf2-sha1:<iterations>:<saltHex>:<hashHex>`. For example:
`v1:pbkdf2-sha1:100000:` followed by 32 hex characters of salt, `:`, and 40 hex characters of hash.

- **KDF:** PBKDF2-HMAC-SHA1 (`SecretKeyFactory "PBKDF2WithHmacSHA1"`). This is the only PBKDF2
  variant available on every supported API level (21+); `java.util.Base64` and the SHA-256
  variants need API 26. HMAC-SHA1 has no known weakness when used inside PBKDF2. Characters are
  encoded as UTF-8 by the provider.
- **Parameters:** 100,000 iterations, 16-byte random salt (`SecureRandom`), 20-byte output.
  Measured on an API 35 emulator on Apple silicon: 240 ms per check. Expect roughly 0.5–1 s on
  low-end phones. Checks always run on `SecurityExecutor`, never on the main thread.
- **Comparison:** constant time (`CredentialHasher.constantTimeEquals`).
- **Upgrades:** `verify()` returns `MATCH_NEEDS_REHASH` when a record uses a different iteration
  count than `DEFAULT_ITERATIONS`. `PinManager` then rewrites it after a successful check, so
  raising the default upgrades users the next time they unlock.
- **Answer normalisation** (`CredentialHasher.normalizeAnswer`): NFKC, lower-cased with
  `Locale.ROOT`, and only letters and digits kept. "Mr. Fluffy", "mr fluffy" and "MRFLUFFY" all
  match. At least 3 letters or digits are required.
- **Secrets in memory** are `char[]` and are wiped after use. They are never put in a `Bundle`,
  an `Intent`, saved state or logs. Secret text fields use `saveEnabled="false"`, and
  rotation-safe state lives in ViewModels.
- **First run vs. corruption:** a *missing* `pin.record` means first run, so `PinSetupActivity`
  starts. A record that exists but cannot be parsed returns `MALFORMED` and never falls back to
  setup, because that would be a bypass. The user recovers with the security question instead.
  `setInitialCredentials` refuses to overwrite an existing PIN.

## 3. Lockout

`LockoutPolicy` maps consecutive failures to a wait before the next attempt is accepted.

| PIN: failed attempts | Wait |
|---|---|
| 1–4 | none |
| 5 | 30 s |
| 6 | 1 min |
| 7 | 5 min |
| 8 | 15 min |
| 9 | 30 min |
| 10+ | 60 min |

| Security answer: failed attempts | Wait |
|---|---|
| 1–3 | none |
| 4 | 15 min |
| 5 | 1 h |
| 6 | 4 h |
| 7+ | 24 h |

The PIN counter covers the lock screen, "change PIN" and "confirm with PIN" (`PinFlows.requirePin`).
A correct PIN clears it. A successful reset through the security question clears both counters.

**How an attempt is processed** (`PinManager.attempt`):

1. If a wait is still running, reject without hashing.
2. Increment the failure counter and `commit()` it **before** hashing. Killing the app
   mid-check therefore cannot give a free guess. If the commit fails, the attempt is refused.
3. Hash and compare.
4. On success, clear the counter (and rehash if needed).

**Clock handling:** waits are measured with `SystemClock.elapsedRealtime()`, which the user
cannot change, so moving the wall clock does not shorten them. `elapsedRealtime` restarts at 0
on reboot. To detect that, each counter also stores `bootRef = currentTimeMillis −
elapsedRealtime` (the approximate boot time). If elapsed time went backwards, or `bootRef` moved
by more than 2 minutes, the wait is re-anchored to start now. This can only make the wait
longer, never shorter.

**On the lock screen**, a wrong PIN shows the toast "Incorrect PIN". From the second wrong PIN in a
row (`PinManager.getPinFailures()`), the toast also hints at the forgot gesture: "Incorrect PIN.
Forgot it? Hold the middle of the screen for 2 seconds." When a lockout starts, or the user tries
during one, the screen shows "Try again in …. Forgot your PIN? Hold the middle for 2 seconds." On a cold start
it closes the task (`finishAffinity()`); on the relock screen shown over a running diary it only
moves the task to the background (`moveTaskToBack`, section 4), so unsaved work survives.
Relaunching does not help, because the wait is persisted, but the forgot gesture still works during
a PIN lockout. The idle stealth screen itself shows nothing.
Keep these strings short: Android 12+ cuts text toasts to two lines.

**Reset token:** a correct security answer returns a single-use token that is valid for 5
minutes. It is held in memory only, and only the most recent token is valid. `resetPin(token,
newPin)` consumes it.

## 4. App lock and screen protection

- `AppLock` keeps a process-wide "locked" flag. `AppLock.lockNow()` sets it at once (Lock now,
  section 8). `MainActivity.onStart()` shows
  `LockScreenActivity` in relock mode whenever the app is locked. The lock screen also uses
  relock mode when the launcher opens it on top of a diary task that is still running (it is not
  the task root), so unlocking returns the user to the screen they were on.
- Leaving the app locks it. The one exception is a system screen that the app opens itself (the
  file and folder pickers, permission dialogs, system settings): `AppLock.launchExternal` sets a one-shot skip that is valid for
  `SKIP_LOCK_MAX_AWAY_MS` (2 minutes). Every picker callback cancels it first.
- **Lockout on the relock screen (v5.0, bug B1):** when a lockout starts on the lock screen shown
  over a running diary, the task is only moved to the background (`moveTaskToBack`). Before v5.0
  it called `finishAffinity()`, which destroyed `MainActivity` and the entry being written. The
  lock screen stays on top of the task and the lockout is persisted, so returning to the app shows
  the lock screen again and the wait still applies. A lockout on a cold start from the launcher
  (nothing underneath) still closes the task.
- **Opening the editor from the reminder (v6.0):** the request waits in `AppLock` until the app is
  unlocked and is dropped when the app is left or locked (section 10).
- **Forgot PIN:** on the lock screen, with no digits typed, hold the middle strip for 2 seconds.
  A dark bottom sheet asks the security question, then the new PIN twice, then unlocks.
- `FLAG_SECURE` is set on every window the app creates (see the table in section 1), before a dialog is first shown.
- Secret text fields (security answer, custom question, backup password) use `flagNoExtractUi`, so a landscape fullscreen keyboard does not copy their text into its own, unprotected window.

## 5. Encrypted backup format (`.ddbackup`, version 1)

Export writes `DigitalDiary-yyyy-MM-dd.ddbackup` through `ACTION_CREATE_DOCUMENT`. The payload is
the CSV from `DiaryBackup`, gzip-compressed (`BackupFiles`), then encrypted (`BackupCrypto`).
All integers are big-endian. Since v6.0 the CSV header has twelve columns (`day`, `month`, `year`,
`id`, `group`, `desc`, `text`, `created_at`, `updated_at`, `favorite`, `mood`, `tags`); the headers of
v5 (without `tags`) and v2.0-v4.0 (the first seven) are still read. This is a payload change only:
the container stays version 1. Drafts and the trash are not part of a backup. The automatic backup
(section 11) writes the same format.

| Offset | Size | Field | Value in v1 |
|---|---|---|---|
| 0 | 8 | Magic | ASCII `DDBACKUP` |
| 8 | 1 | Format version | `0x01` |
| 9 | 1 | Flags | bit 0 = payload is gzip (always set). Any other bit means unsupported. |
| 10 | 1 | KDF id | `0x01` = PBKDF2-HMAC-SHA1, 20-byte output |
| 11 | 1 | Cipher id | `0x01` = AES-256-GCM, 12-byte nonce, 128-bit tag |
| 12 | 4 | Iterations | unsigned, 1 to 20,000,000. Export uses 600,000. |
| 16 | 16 | Salt | random |
| 32 | 12 | Nonce | random |
| 44 | 16 | Key-check value | see below |
| 60 | n + 16 | Ciphertext, then the GCM tag | — |

**Key derivation:**

```
master = PBKDF2-HMAC-SHA1(UTF-8(NFC(password)), salt, iterations, 20 bytes)
encKey = HMAC-SHA256(master, "DigitalDiary backup v1 enc"   || 0x01)          32 bytes
check  = HMAC-SHA256(master, "DigitalDiary backup v1 check" || 0x01)[0..16)
```

- The whole 60-byte header is the GCM **additional authenticated data**, so changing any header
  byte makes decryption fail.
- The **check value** lets import tell "wrong password" (check differs) apart from "damaged file"
  (check matches but the GCM tag fails). It gives an attacker nothing that the GCM tag does not
  already give.
- 600,000 iterations took 1.16 s on the API 35 emulator. The work runs on a background thread
  behind a progress dialog.

**Limits and errors:** files are capped at 64 MiB and the decompressed payload at 256 MiB.
Decoding is strict UTF-8. Reading the header checks the magic, then the version, then the
length; an unknown version reports "made by a newer version" even when the file is short.

| `BackupException.Reason` | Meaning |
|---|---|
| `NOT_A_BACKUP` | No magic, and not a valid plain CSV or `==>>` file |
| `WRONG_PASSWORD` | Check value does not match |
| `DAMAGED` | Truncated file, bad iteration count, GCM failure, bad gzip or bad CSV |
| `UNSUPPORTED_VERSION` | Unknown version, flags, KDF or cipher |
| `TOO_LARGE` | Over a size cap |
| `VERIFY_FAILED` | Export read-back did not match; the half-written document is deleted |

**Writing safely** (`BackupWriter`): after writing, export reads the document back, decrypts it with the same
keys and compares the row count. Only then is the time recorded as the last backup
(`PrivacyPrefs.last_backup_at`). If anything fails, it deletes the document so no unreadable
backup is left behind.

**Importing:** the whole file is parsed first, then checked by `DiaryBackup.checkImportable`: any
title over 500 characters, text over 200,000 characters, or day entry with a date that does not
exist (31 February) rejects the whole import (`ENTRY_TOO_LONG`, `INVALID_DATE`), and the message
names the entry's date, never its text. Rows are then merged by id inside one transaction
(`ImportPlanner`): existing rows are never changed, months the diary already has are merged into the
existing month, and entries whose month is missing get one. An imported entry that is in the trash leaves it, with the trash's version of its text. The result message reads "Imported: N
added, M already present" (plus "Months merged with yours: K"). Unencrypted backups from older
versions (v2 CSV with a header row, and v1 `==>>` files) are still accepted, but only after a
confirmation dialog that says they are not encrypted.

**Reference vector** (also in `BackupCryptoTest` and `SecurityCryptoDeviceTest`): password
`correct horse battery`, 1,000 iterations, salt `00 01 … 0f`, nonce `a0 a1 … ab`, flags `0x01`,
payload the UTF-8 bytes of `hello, diary ☃`:

```
44444241434b555001010101000003e8000102030405060708090a0b0c0d0e0f
a0a1a2a3a4a5a6a7a8a9aaabfb4dfc18060563b43df561cf5952fcff6d70e8ea
40e020b7703f2a241e2d36b6de9700fda39ef6eb2c871b3c68652123
```

### Decrypting a backup without the app

This uses Python 3 with the `cryptography` package, for example to recover a backup on a
computer:

```python
import sys, struct, hashlib, hmac, gzip, unicodedata
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

data, password = open(sys.argv[1], "rb").read(), sys.argv[2]
assert data[:8] == b"DDBACKUP" and data[8] == 1, "not a v1 .ddbackup file"
flags, iterations = data[9], struct.unpack(">I", data[12:16])[0]
salt, nonce, check = data[16:32], data[32:44], data[44:60]

master = hashlib.pbkdf2_hmac("sha1", unicodedata.normalize("NFC", password).encode(),
                             salt, iterations, 20)
enc_key = hmac.new(master, b"DigitalDiary backup v1 enc\x01", hashlib.sha256).digest()
expected = hmac.new(master, b"DigitalDiary backup v1 check\x01", hashlib.sha256).digest()[:16]
if not hmac.compare_digest(expected, check):
    sys.exit("wrong password")
payload = AESGCM(enc_key).decrypt(nonce, data[60:], data[:60])  # header is the AAD
print((gzip.decompress(payload) if flags & 1 else payload).decode("utf-8"))
```

### Adding format version 2

Make these changes in this order:

1. **Never change how v1 is read.** v1 files must open forever, and the golden test must keep
   passing unchanged.
2. In `BackupCrypto`, add `FORMAT_VERSION_2`. In `Header.parse`, branch on the version byte
   (offset 8) **before** any length or field checks, because v2 may have a different header
   size. Return a header that records its version and length.
3. Give v2 its own KDF and cipher ids, and its own HMAC info strings (for example
   `"DigitalDiary backup v2 enc"`), so keys never collide with v1. If the header grows, the AAD is
   the whole v2 header.
4. Write v2 only from `seal()`. Keep a v1 `open` path, and leave `MAX_ITERATIONS`/limits per
   version.
5. If the payload changes (for example new CSV columns), version it in `DiaryBackup` (accept the
   old header row too), not in the container.
6. Add a v2 golden vector next to the v1 one in `BackupCryptoTest` and
   `SecurityCryptoDeviceTest`, plus tests that v1 still opens, that v2 opens, and that a v3
   byte reports `UNSUPPORTED_VERSION`.
7. Update the table above and the decrypt snippet.

## 6. Accessibility trade-off

The stealth lock screen draws nothing, but `PinPadView` exposes its zones to TalkBack as virtual
buttons ("1" to "6", "Check", with a long-press action for "Forgot PIN"). Blind users can
therefore unlock, at the cost that an accessibility service can see the zone layout. The layout is
not secret anyway: the setup screens show it. The PIN itself is never announced.

## 7. Tests

- JVM: `CredentialHasherTest`, `PinRulesTest`, `PinBufferTest`, `PinManagerTest` (lockout
  schedule, reboot re-anchoring, commit-before-hash, reset tokens, malformed records),
  `BackupCryptoTest` (golden vector, tampering, wrong password, versions, limits),
  `BackupFilesTest`, `AppLockTest`.
- Device: `SecurityCryptoDeviceTest` checks the RFC 6070 PBKDF2 vectors and the golden backup on
  the Android crypto provider, and logs timings under the tag `SecurityCryptoTiming`.
- v5.0: `AppLockTest` (Lock now), `PrivacyPrefsTest` (backup reminder rule), `LauncherAliasesTest`
  (exactly one launcher entry for every choice) and the device test `LauncherAliasesDeviceTest`
  (every alias targets the lock screen, which is not exported; switching leaves one launcher
  entry). `DiaryBackupTest` (import length and date checks, the message names the date, not the
  text) and `ImportPlannerTest` (existing rows never changed). Device tests `DiaryDaoTest` and
  `DiaryRepositoryTest` (Delete all clears entries, trash and drafts; a failed write reports an error
  instead of crashing), `MigrationTest` (1 → 2 and 2 → 3 keep every row).
- v6.0: `AppLockTest` (a write request waits for the unlock), `PasswordBoxTest` (seal, open, lost or
  damaged key), `OwnBackupsTest` (only the app's own unchanged files are deleted), `OldBackupsTest`
  (backups of every earlier version open), `ExportTextTest`, `TrashedEntryTest`. The real Keystore,
  folders and WorkManager have no automated tests.

## 8. Protect features (v5.0)

### Lock now
"Lock now" (a lock icon on the home toolbar, and Settings > Security) calls `AppLock.lockNow()`,
hides the content and shows the stealth lock screen in relock mode on top of the current screen.
The correct PIN returns to that screen; Back on the lock screen sends the app to the background.
`lockNow()` also withdraws a pending file-picker skip (`skipNextLock`) and a request to open the
editor (section 10).

### Privacy cover
`MainActivity` makes its whole content (`main_root`: toolbar and screens) invisible in `onStop()`
(except for rotation) and whenever `onStart()` finds the app locked; only an unlocked `onStart()`
shows it again. The first frame drawn when the app comes back, before the lock screen appears, is
therefore empty. On Android 13+ the Activity also calls `setRecentsScreenshotEnabled(false)`, so
no snapshot of the diary is kept for Recents or reused as the starting window (release builds
already blank it with `FLAG_SECURE`; this also covers `-PallowScreenshots` debug builds). The
stealth pad disables the default focus highlight, which otherwise drew a grey overlay on the black
screen after a key event. `MainActivity`'s debug `Log.d` calls were removed.

### Disguised launcher icon and name
`LockScreenActivity` has no launcher intent filter and is not exported. The manifest declares four
`<activity-alias>` entries that target it: `LauncherDefault` (Digital Diary, enabled on a fresh
install), `LauncherNotes`, `LauncherCalculator` and `LauncherWeather` (disabled). Settings >
Privacy > App icon asks for confirmation (`ConfirmDialogFragment`, survives rotation), then
`LauncherAliases.apply` enables the chosen alias and then disables the others with
`PackageManager.setComponentEnabledSetting(..., DONT_KILL_APP)`, so there is never no launcher
entry; the choice is mirrored in `PrivacyPrefs.launcher_alias`, but the component state is the
source of truth. `LockScreenActivity` and `MainActivity` set the task description (Recents label
and icon) to the enabled alias.

The disguise icons are plain vector drawings made for this app (a lined page, a keypad, a sun and
cloud), not copies of any real app's icon.

Limits: the launcher may take a few seconds to update; home-screen shortcuts to the old alias
disappear; Android may close the app's task when the alias it was started from is disabled (the
confirmation says so; the app is locked again when reopened). The package name, the system
Settings > Apps entry, notifications of the system itself and the uninstall dialog still say
Digital Diary. Updating from v4.0 replaces the old launcher component (`.LockScreenActivity`) with
`.LauncherDefault`, so a home-screen shortcut made with v4.0 may disappear once; the app-list entry
is unaffected.

### Stealth splash (Android 12+)
From Android 12 the system draws a splash screen from the launched activity's theme, by default
the app icon on the window background, which would have shown the Digital Diary icon before the
black lock screen. `values-v31/themes.xml` gives `Theme.DigitalDiary.Stealth` a black splash
background, a transparent icon and a black icon background, so the launch looks like the lock
screen itself.

### Keyboard learning
Settings > Security > Private keyboard (`keyboard_learning_off`, default on). The entry editor,
the search field and the tag fields (`TagsSheet`, `SearchTagsSheet`) set
`IME_FLAG_NO_PERSONALIZED_LEARNING` when it is on. It is a request to the keyboard, which may ignore it.

### Backup reminder
Settings > Backup shows the last verified export in the Export summary ("Last backup: never /
today / yesterday / N days ago", from `PrivacyPrefs.last_backup_at`, which `BackupViewModel` and `AutoBackup` set).
"Backup reminder" (Off / 7 / 14 / 30 / 90 days, default 30, `backup_reminder_days`) controls an
in-app Snackbar on the home screen with an "Export" action. It is shown only inside the unlocked
app, never as a notification, at most once a day (`backup_reminder_shown_at`), only when the diary
has entries, and only when the last backup is older than the chosen period; a diary that was never
backed up is measured from when the reminder was first checked (`backup_reminder_anchor_at`), so a
new diary is not reminded on day one. The rule is `PrivacyPrefs.shouldShowBackupReminder`.
While the automatic backup is on, the reminder is not shown; a message about a failed automatic
backup takes its place (section 11).

## 9. Data on the device (v5.0)

### Drafts
The editor autosaves an unsaved entry to the `entry_draft` table (one row per entry or new entry) 1.5 s
after a change and when the app stops or locks, so a lockout, a crash or a kill does not lose text.
Drafts sit in the same app-private Room database as the entries and get the same protection (and
the same limit: not encrypted at rest). They are never written to `SharedPreferences` or logs, and
never backed up. (Like any Android form, the open editor's text is also part of its saved
instance state, so it survives rotation and process death.) A draft is deleted when its entry is saved or the
draft is discarded, when its entry or month is deleted, and by Delete all data.

### Trash (v6.0)
Deleting an entry or a month moves the entries, with their whole text, to `trash_table` in the same
database. **Deleted text therefore stays on the device for up to 30 days** (`TrashedEntry.KEEP_MILLIS`),
with the same protection and the same limit as the diary: behind the PIN, not encrypted at rest.

- `Upkeep` deletes older entries on the first opening of the app on a new day (also before the PIN),
  and in the background while the automatic backup is on. If the app is not opened and the automatic
  backup is off, they stay until the next opening.
- To erase text at once: Settings > Trash, then "Delete for good" or "Empty trash". Both also
  truncate the `-wal` file. Delete all data erases the trash too.
- The trash is never part of a backup, but a backup made before the deletion still has the entry.

### Deleting
`DiaryRoomDatabase.SECURE_DELETE` turns on `PRAGMA secure_delete` for the writing connection, so
SQLite overwrites deleted rows with zeros instead of leaving them in free pages. Delete all data
(after the PIN and a final confirmation) deletes entries, months, trash and drafts in one transaction, then runs
`PRAGMA wal_checkpoint(TRUNCATE)`, `VACUUM` and `PRAGMA wal_checkpoint(TRUNCATE)` again (`VACUUM`
writes through the WAL). Afterwards neither the database file, its free pages nor the `-wal` file
holds the deleted text. The counts shown before deleting are plain `COUNT(*)` queries taken before
the PIN check and again before the confirmation, so they include every stored entry (also ones
whose month folder is missing); if counting fails, nothing is deleted. Files outside the app
(exports, automatic backups, PDF and text files) are not deleted.

### Preferences (v6.0)
Two things that come from the diary are stored outside the database, in the app's default
`SharedPreferences`, in plain form:

- **Words hidden in statistics** (`stats_hidden_words`, `StatsPrefs`): the words themselves, in lower
  case and without accents. They can say something about the diary.
- **The last ten random entries** (`home_recent_random`, `HomePrefs`): ids only, no text.

Neither is backed up. Delete all data deletes both.

### Logs and release builds
No class logs diary content. Database errors are logged only as the exception's class name.
Release builds are shrunk and obfuscated by R8 (`minifyEnabled`, `shrinkResources`), and
`proguard-rules.pro` removes `Log.v`, `Log.d` and `Log.i` calls. `FLAG_SECURE` is always on in
release builds (section 4).

### Imports
Imports are all-or-nothing and add-only: size caps and strict parsing (section 5), length limits
and real dates (`checkImportable`), then one transaction that never changes or replaces an
existing row. An empty month id in a backup row is repaired with a fresh, unmatched id rather than
crashing the import.

## 10. Daily writing reminder (v5.1)

An optional notification, once a day at a time the user picks (Settings > Reminders), asking them
to write. Off by default.

- **No diary content.** The title and text are fixed strings ("Time to write", "Take a few minutes
  for today's entry"). The notification is `VISIBILITY_PUBLIC` because there is nothing private in
  it. "Skip days I wrote" only counts the entries dated today (`countEntriesOnDay`, a `COUNT(*)`);
  no entry text is read.
- **Opening it goes through the lock.** The content intent is an immutable `PendingIntent` for
  `ReminderTapActivity`, which shows nothing and starts `LockScreenActivity` with
  `EXTRA_WRITE_TODAY`; neither is exported. The lock screen notes the
  request with `AppLock.requestWrite`: only today's date, in memory. **It is served only after
  unlocking:** `AppLock.writeRequest()` returns 0 while the app is locked, and leaving the app or
  Lock now drops the request. After the PIN, `MainActivity` opens today's entry. If the diary is
  already open and unlocked, no PIN is asked. `MainActivity` stays unexported.
- **Receivers.** `WritingReminderReceiver` (shows the reminder, arms the next one) is not exported;
  only the app's own immutable `PendingIntent` reaches it. `WritingReminderRescheduler` is exported
  for the system's boot, package-replaced, time, time-zone and exact-alarm-permission broadcasts,
  and only re-arms the alarm, so a spoofed broadcast can at most reschedule it.
- **Permissions.** `POST_NOTIFICATIONS` (Android 13+) is asked for only when the user switches the
  reminder on, under `AppLock.launchExternal` so the system dialog does not trigger the re-lock;
  the system notification settings are opened the same way. `USE_EXACT_ALARM` (Android 13+, granted
  at install) and `SCHEDULE_EXACT_ALARM` (Android 12 only, `maxSdkVersion="32"`) give an exact
  alarm; without them the app falls back to an inexact one. `RECEIVE_BOOT_COMPLETED` re-arms it
  after a restart.
- **Disguise.** Android labels every notification with the application's name, not the launcher
  alias, so the header reads "Digital Diary" even with the Notes, Calculator or Weather icon. The
  reminder's summary in Settings says so when both are on. Users who rely on the disguise should
  leave the reminder off.

## 11. Automatic backup (v6.0)

Off by default, Android 6 or newer. It writes encrypted backups (section 5) to a folder the user
picks, also while the app is locked or closed. For that, the app must know the backup password.

- **Where the password is.** `PasswordBox` encrypts it with AES-256-GCM. The key (alias
  `auto_backup_password`) is made in the Android Keystore and cannot be exported. The result is
  stored as hex in the private preferences file `auto_backup`, key `password`. The password is never
  stored in plain form, shown again or logged.
- **What that means.** A copy of the app's files is not enough to read the password, because the key
  stays in the Keystore of that phone. But the key needs no PIN and no screen lock, or backups in
  the background would fail. So root, or code that runs as the app, can use it to decrypt the
  password. Such an attacker can read the diary itself anyway (section 1), but the password also
  opens the backups and anything else it is used for. Use a password of its own.
- **PIN.** Turning the automatic backup off and changing the password need the PIN. Files made before
  a change keep the old password.
- **Turning it off** deletes the stored password and the key and gives up the access to the folder.
  The files stay.
- **A lost key** (some phones lose Keystore keys) stops the backups with a message that asks for the
  password again. Existing files are not affected, but only the user's own memory of the password
  opens them: the app has no way to show it.
- **The folder.** The app gets lasting access to the picked folder only. It never lists it, and
  deletes only files that it made itself (`OwnBackups`, the newest 5 are kept). Another app that
  can read the folder sees the file names, which begin with "DigitalDiary-auto" even with a disguised icon.
- **No notification.** Failures are shown only inside the unlocked app (`AutoBackupNotice`).
- **Permissions.** WorkManager adds `WAKE_LOCK`, `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE` to
  the merged manifest. All are granted at install without a dialog. The work asks for no network, and
  there is still no `INTERNET` permission. Two of WorkManager's components are exported,
  `SystemJobService` and `DiagnosticsReceiver`; the system permissions `BIND_JOB_SERVICE` and `DUMP`
  keep other apps out.

## 12. PDF and text files (v6.0)

"Save as PDF or text" (month and year menus, month screen, Search and, since v6.1, Settings) writes entries to a file that is
**not encrypted**. The sheet says so before the file is made: "Anyone who gets this file can read it.
Unlike a backup, it is not encrypted."

- It happens only on request, in the unlocked app; the PIN is not asked again.
- The user picks the place in the system's file picker. The app keeps no copy.
- If the app is locked when the picker returns, nothing is written until it is unlocked. If writing
  fails, the file is deleted.
- Neither Delete all data nor the trash affects these files. They cannot be imported.
