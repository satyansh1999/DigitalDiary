# v5.0 WP-B Writing

Branch `v5-writing`. Screens: month (`DayFragment`), entry view (`DayViewFragment`), editor
(`DayEditFragment`). Codes against the phase-0 contract in `data.md`.

## What was built

| Plan id | Feature | Where |
|---|---|---|
| I1, B1/B2 | Draft autosave and restore | `DayEditFragment`, `DayFragment`, `DraftPolicy` |
| B2, B9 | Save waits for the write; deleted entry/month handled | `DayEditFragment` (`EditorState`) |
| — | Favourite (star) and mood (5 levels) | `MoodPicker`, editor, view, `item_entry.xml` |
| B5, I3 | Length limits, no keyboard learning | `DayEditFragment` |
| — | Word count, reading time | `WordCount`, editor, view |
| — | Writing prompts | `view_editor_fields.xml`, `strings_writing.xml` (`writing_prompts`, 42 prompts) |
| — | `#hashtags` as chips, tap to search | `HashtagParser`, `DayViewFragment` |
| B5, I7 | Month list uses previews | `DayFragment` (`getEntryPreviewsInFolder`, `EntryDateComparator.PREVIEWS`) |
| I5, I6 | Month delete with Undo; rotation-safe confirmations | `DayFragment`, all three screens use `ConfirmDialogFragment` |

## User-facing text for the README

- **Never lose a word.** The editor saves a private draft on the device while you type (and
  when you leave the app or it locks). If the app is closed before you save, the month shows
  "Unsaved draft from …" with **Continue**, and the editor offers **Restore unsaved draft?**.
  Drafts are never backed up and are deleted once the entry is saved or discarded.
- **Save you can trust.** The editor closes only when the entry is really saved. If saving
  fails, your text stays on screen (and in the draft) with a **Retry** button. If the entry was
  deleted meanwhile, you can save your text as a new entry.
- **Favourites and mood.** Star an entry (in the editor or straight from the entry view) and
  pick an optional mood from five faces, Awful to Great (tap again to clear). Both show on the
  month's entry cards and in the entry view.
- **Word count and reading time** as you write and when you read.
- **Need inspiration?** When an entry is empty, a small chip offers a random writing prompt;
  **Use** puts it in the title (or at the top of the text).
- **#hashtags.** Write `#trip` anywhere in an entry; the entry view lists its tags, and tapping
  one searches for it.
- **Undo for deleting a month**, right after it is deleted.
- **Private keyboard.** The editor asks your keyboard not to learn from what you type
  (incognito mode in Gboard). Can be turned off in Settings.

## For ARCHITECTURE

**Editor state and drafts.** `DayEditFragment` keeps the form in instance fields saved in the
instance state, plus a small fragment-scoped `EditorState` ViewModel for what must survive a
rotation while a write is in flight (`saving` and the one-shot save outcome: saved new / saved
update / entry gone / failed). Repository callbacks capture only that ViewModel and
`AppViewModel`, never the fragment, so a result that arrives during a rotation is handled by the
new view. Autosave is a 1.5 s debounce on any change (text, date, mood, star) plus a save in
`onStop`; it writes an `EntryDraft` (key `<folder>/<entry|new>`) only while the form differs from
what was loaded, and clears it otherwise. It starts only after the stored draft has been dealt
with (`mDraftChecked`), so a fresh form never overwrites an older draft before the user chooses.
`DraftPolicy` (pure) decides what is offered: any content for a new entry; for an existing entry
only a draft saved after the entry's `updated_at` that differs from it. The restore dialog is a
non-cancelable `ConfirmDialogFragment` (Restore / Discard) so Back cannot silently throw a draft
away. `DayFragment` checks in `onResume` for a new-entry draft of its month, else the latest
draft if it belongs to one of its entries, and shows a card; "Continue" sets
`DayEditFragment.KEY_RESTORE_DRAFT` in its own back-stack `SavedStateHandle`, which the editor
reads (and removes) in `onCreate` to restore without asking. Save success, Discard and delete
clear the draft (the repository's single-thread executor keeps the order of these writes).

**Lists, limits, words and tags.** The month list binds `EntryPreview`s (300-char preview, no
full text), so a huge entry cannot break it; swipe/long-press delete first reads the full row
(`getEntry`, observed once) so Undo can re-insert it unchanged. Title and body have
`InputFilter.LengthFilter`s of 500 / 200,000 chars (widened to the stored length for an older,
longer entry so nothing is cut). Unless turned off (`PrivacyPrefs.isKeyboardLearningOff`, default
on), both fields get `IME_FLAG_NO_PERSONALIZED_LEARNING`; the v4 `privateImeOptions` that hide
Gboard's mic stay. `WordCount` counts runs of letters/digits/combining marks (joined by
`' ’ - _`, and `. , :` between digits) and counts CJK/kana per character; reading time is
words / 200 rounded up. `HashtagParser` finds `#tag` at a word start (letters, digits, marks,
`_`, any script, at least one letter, at most 50 chars), unique case-insensitively. Month delete
uses `deleteFolderForUndo`; the Undo Snackbar is shown on the NavHostFragment's container (which
outlives the month screen), anchored to the home screen's FAB, and dismissed on the next
navigation.

## Requests for files WP-B does not own

1. **`DiaryEntry.MAX_TITLE_LENGTH` / `MAX_TEXT_LENGTH` (WP-A).** Not present on
   `release/v5.0` when this was written. `DayEditFragment.MAX_TITLE_LENGTH = 500` and
   `MAX_TEXT_LENGTH = 200_000` carry a TODO; at integration replace them with the `DiaryEntry`
   constants.
2. **`NavHelper` (shared).** Optional: a `postMessage` variant with an action (e.g. "Undo") would
   let the month screen hand the month-delete Undo to the home screen's own Snackbar instead of
   showing it on the activity's container.
3. **`strings.xml` (nobody).** `delete_month_message` still says "This can't be undone." The
   month screen now uses its own `delete_month_undoable_message` (strings_writing.xml); if home
   (WP-C) also offers Undo, the old plural may become unused.
