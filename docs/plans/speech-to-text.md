# Plan: speech-to-text dictation for diary entries

Status: **implemented in v4.0** (written and implemented 2026-12-20): `DictationController`,
`DictationText` (+ `DictationTextTest`), mic button and live-text line in `fragment_day_edit.xml`,
`res/values/strings_dictation.xml`. Deviations and decisions:

- **Stale names in this plan:** the body field is `@id/edit_entry_body` and the title (stored as
  the entry's description) is `@id/edit_entry_title`. `DayEditFragment` has no
  `setFormEnabled(false)`; it gates on `mLoaded` and disables the date button until the entry has
  loaded, so the mic button is disabled the same way. `MonthFragment` no longer opens Settings;
  the settings page is opened under `AppLock.launchExternal` (the `BackupController` pattern),
  and the permission request runs under it too, with `cancelSkipNextLock()` in both results.
- **Mic placement (R1):** at the end of the date row, not inside the body field: it stays visible
  above the keyboard, never covers text, and dictates into whichever field has focus (body by
  default). The live text shows on a line between the title and the body. Listening state:
  primary-coloured button with a stop icon (not "mic-off", which reads as "muted") pulsing via
  an alpha animation (skipped when animations are off).
- **Segmented session type:** `EXTRA_SEGMENTED_SESSION` = `EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS`
  with 5 minutes, not the complete-silence type: Google's on-device service caps the silence
  length at 10 s. The length extras **must be `int`s**: the service reads them with `getInt()`,
  and a `long` reads as 0 and silently disables the segmented session (seen in logcat). The
  controller also stops after 5 minutes without recognised speech, treats `onResults` (a
  recogniser without segmented sessions) as a final segment, and gives up 3 s after a stop if
  the recogniser never reports the end.
- **R4 extras:** a selection is replaced (as typing would); a space is also added *after* the
  segment when the cursor was before a letter or digit; a new line counts as a sentence start;
  the recogniser's own capitalisation is otherwise kept. Inserted with `Editable.replace`.
- **R6:** a short rationale dialog is shown before every system request (also the first), then
  "denied" gives a Snackbar, and a denial with no rationale allowed ("don't ask again") offers
  Open settings.
- **R8:** handled from the recogniser's errors rather than a pre-check: `ERROR_LANGUAGE_UNAVAILABLE`
  shows a Snackbar with a **Download** action (`triggerModelDownload`, which shows the system's
  own download confirmation), `ERROR_LANGUAGE_NOT_SUPPORTED` a message.
- **R9:** dictation is *cancelled* (not stopped) in `onPause`, so the phrase in progress is
  dropped; the recogniser is released in `onDestroyView`.
- Manifest: `RECORD_AUDIO` plus the `<queries>` entry; the app still has no `INTERNET` permission.


## Goal

Let the user dictate a diary entry instead of typing it, using Android's built-in
`SpeechRecognizer` with the **on-device** recogniser in a **segmented (continuous) session**.
Audio never leaves the phone. Target devices: Android 15+ (the owner uses Android 17); the
feature is simply hidden on older devices, and the rest of the app keeps minSdk 21.

## Requirements

### Functional
1. **R1 – Mic button** on the entry edit screen (`DayEditFragment` / `fragment_day_edit.xml`),
   next to the entry body field (`@id/edit_text`).
2. **R2 – Tap to start, tap to stop.** One tap starts listening; tapping again stops. Dictation
   continues across normal pauses until stopped (segmented session), or until a generous
   session limit (default 5 minutes) is reached.
3. **R3 – Live feedback.** While listening, the button shows a clear "listening" state (icon
   change + pulse/animation), and partial text is shown as it is recognised (e.g. as a hint line
   or a temporary span) without being committed until the segment is final.
4. **R4 – Insert at cursor.** Each final segment is inserted at the current cursor position in
   the field that has focus (body by default; also the description field if focused), with
   sensible spacing (add a space before the text when the preceding character isn't whitespace;
   capitalise the first letter after a sentence end or at the start of the field).
5. **R5 – Undo-friendly.** Dictated text is ordinary editable text; nothing is saved until the
   user taps Save, exactly as with typed text.
6. **R6 – Permission.** Requests `RECORD_AUDIO` on first use with a short rationale. If denied,
   show a message; if permanently denied, offer to open the app's settings page. Use
   `AppLock.skipNextLock()` before opening Settings (same pattern as the storage flow in
   `MonthFragment`).
7. **R7 – Availability gating.** Show the mic button only when **all** hold:
   API ≥ 33 (segmented sessions) **and** `SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)`.
   Otherwise hide it (no fallback to cloud recognition).
8. **R8 – Language.** Use the device's current locale by default. If the on-device model for that
   language isn't installed, show a message explaining how to download it
   (Settings → Google → speech / offline speech recognition); optionally trigger the download via
   `SpeechRecognizer.triggerModelDownload(intent)` (API 33+).
9. **R9 – Stops cleanly** when the user navigates away, the screen is rotated, the app goes to the
   background, or the lock screen appears. Already-committed text is kept; partial text is dropped.

### Non-functional
- **Privacy:** on-device recogniser only (`createOnDeviceSpeechRecognizer`); never log recognised
  text; no audio is stored.
- **Size/performance:** no bundled models or new libraries (expected APK growth: a few KB).
  Recognition runs in the system process; the app only handles callbacks on the main thread.
- **Accessibility:** mic button has a content description that changes with state
  ("Start dictation" / "Stop dictation"); minimum 48 dp touch target.
- **Compatibility:** minSdk stays 21; all new APIs guarded by `Build.VERSION.SDK_INT` checks and
  `@RequiresApi(33)` on the helper class, so lint `NewApi` stays clean.

### Out of scope (possible later)
- Spoken punctuation commands ("comma", "new line") beyond what the engine produces.
- Language picker in the UI.
- Dictation on Android < 13 or via cloud recognition.
- Saving audio recordings with entries.

## Implementation plan

1. **Manifest** – add `<uses-permission android:name="android.permission.RECORD_AUDIO" />`
   and, for package visibility (API 30+), a `<queries>` entry for
   `android.speech.RecognitionService`:
   ```xml
   <queries>
     <intent><action android:name="android.speech.RecognitionService" /></intent>
   </queries>
   ```
2. **New class `DictationController`** (`@RequiresApi(33)`, plain Java, in the app package):
   - Owns a `SpeechRecognizer` from `SpeechRecognizer.createOnDeviceSpeechRecognizer(context)`.
   - `start()` builds a `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` intent with:
     `EXTRA_LANGUAGE_MODEL = LANGUAGE_MODEL_FREE_FORM`, `EXTRA_PARTIAL_RESULTS = true`,
     `EXTRA_SEGMENTED_SESSION = true` (use the constant's value for the session type,
     see `RecognizerIntent` docs), `EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS = 5 min`,
     `EXTRA_LANGUAGE = Locale.getDefault().toLanguageTag()`.
   - `RecognitionListener`: `onPartialResults` → listener.onPartial(text);
     `onSegmentResults` → listener.onFinalSegment(text); `onEndOfSegmentedSession` and
     `onError` → listener.onStopped(reason). Map error codes
     (`ERROR_LANGUAGE_NOT_SUPPORTED`, `ERROR_LANGUAGE_UNAVAILABLE`,
     `ERROR_INSUFFICIENT_PERMISSIONS`, `ERROR_RECOGNIZER_BUSY`, `ERROR_NO_MATCH`, …) to
     user-facing messages.
   - `stop()` calls `stopListening()`; `release()` calls `destroy()`. All calls on the main thread.
   - Expose a static `isAvailable(Context)` implementing R7.
3. **Text insertion helper** – a small pure-Java function, e.g.
   `DictationText.insert(String existing, int cursor, String segment) → (newText, newCursor)`,
   implementing R4's spacing/capitalisation rules. Pure Java so it can be unit-tested.
4. **Layout** – add an `ImageButton` / Material icon button `@id/btn_dictate` beside or inside
   the body field in `fragment_day_edit.xml` (consider a `TextInputLayout` end icon), plus a
   small `TextView` for partial text (`@id/dictation_partial`, gone by default). Add mic /
   mic-off vector drawables and strings.
5. **`DayEditFragment` wiring**
   - In `onViewCreated`: if `DictationController.isAvailable()` is false, hide the button.
   - Register a `RequestPermission` activity-result launcher in `onCreate` (same style as
     `MonthFragment`'s launchers).
   - Button click: if listening → stop; else check permission → start.
   - Callbacks: partial → show in the partial TextView; final segment → insert into the focused
     field via the helper, keep cursor after the inserted text; stopped → reset button state,
     hide partial text, show any error message.
   - Stop and release in `onPause` / `onDestroyView` (covers navigation, rotation, background and
     the re-lock screen, R9). Respect the existing `setFormEnabled(false)` state in edit mode:
     disable the mic until the entry has loaded.
6. **Docs** – update README (features, permission) and `docs/ARCHITECTURE.md` (new class,
   permission, privacy note); add `DictationController` / helper Javadoc in the same style as the
   rest of the code.

Estimated effort: about half a day including tests and docs.

## Verification guide

### Automated
- `./gradlew assembleDebug testDebugUnitTest lintDebug` passes, lint has no new `NewApi` or
  `MissingPermission` errors.
- Unit tests for the insertion helper (`DictationTextTest`): empty field, insert mid-word cursor,
  after punctuation (capitalise), after whitespace (no double space), at start of field, cursor
  at end.

### Manual, on an Android 15+ phone (owner's Android 17 device)
Prerequisite: offline speech pack for the phone's language installed.

| # | Steps | Expected |
|---|---|---|
| 1 | Open an entry for editing | Mic button visible next to the body field |
| 2 | Tap mic the first time | `RECORD_AUDIO` prompt; after Allow, listening starts |
| 3 | Deny permission, tap again | Clear message; after "don't ask again", option to open Settings, and returning from Settings does **not** show the lock screen |
| 4 | Dictate a few sentences with 2–3 s pauses | Listening continues across pauses; partial text appears live; each phrase lands in the body field |
| 5 | Move the cursor to the middle of existing text, dictate | Text is inserted at the cursor with correct spacing |
| 6 | Focus the description field, dictate | Text goes into the description |
| 7 | Tap mic again | Listening stops, button returns to idle, partial text disappears |
| 8 | Start dictating, then rotate / press Home / navigate back | Listening stops without a crash; committed text is kept (after rotation) |
| 9 | Turn on airplane mode, dictate | Still works (on-device) |
| 10 | Switch phone language to one without an offline pack, dictate | Helpful "language not downloaded" message, no crash |
| 11 | Dictate, then tap Back without saving | Nothing saved (same as typing) |
| 12 | Dictate, Save, reopen entry | Dictated text persisted |
| 13 | `adb logcat` during dictation | No recognised text appears in the log |

### Older devices (optional)
- On an Android 12 or earlier emulator the mic button is hidden and the edit screen otherwise
  works unchanged.
