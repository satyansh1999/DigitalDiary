# v5.0 WP-A: data and backup (after phase 0)

Branch `v5-data`. Phase 0 (schema v2, shared API) is described in `docs/v5/data.md`; this file
covers the rest of the data work. All API changes below are additive.

## What changed

### Import merges months (B3) and re-homes orphans (B6)
New pure class `ImportPlanner` (JVM-tested in `ImportPlannerTest`), run by
`DiaryRepository.importEntries` inside one transaction against the current rows:

- A row whose id already exists is never written or changed ("already present").
- An incoming month folder for a month/year the diary already has is not created: its entries
  are re-pointed (`group`) to the existing folder. Two folders for the same month inside one file
  (files exported after the old duplicate bug) are merged the same way. If the database already
  has several folders for a month, the one with the smallest id text receives the entries.
- An entry whose month folder is neither in the file nor in the database (or whose `group` is
  not a folder at all) goes into the folder of its own month/year, created if needed, so it is
  visible. Created folders get `created_at`/`updated_at` = now.
- Rows are inserted in file order, folders first, so the same-day order is kept (see B10 below).

`DiaryRepository.ImportResult` now counts **day entries** in `added`/`skipped` (month rows used to
be counted too) and has two new fields, `monthsMerged` and `monthsCreated`. The import toast says
"Imported: N added, M already present", plus ". Months merged with yours: K" when K > 0.

### Empty group in a backup row (B4)
`DiaryBackup.parseRow` repairs an empty `group`: the row (always a day entry, since folders carry
the sentinel) gets a fresh random folder id that matches nothing, so the import treats it as an
orphan and files it under its own month (B6). It is never `null` any more. (The type converters
were already null-safe from phase 0.)

### Length limits and real dates on import (B5, B7)
- `DiaryEntry.MAX_TITLE_LENGTH = 500`, `DiaryEntry.MAX_TEXT_LENGTH = 200_000` (public constants;
  WP-B uses the same numbers for the editor's `maxLength`). Counted in UTF-16 chars, like
  `EditText`.
- `DiaryBackup.checkImportable(List<DiaryEntry>)` rejects the **whole import** (nothing written,
  nothing truncated) if any row has a longer title/text, or if a day entry's date does not exist
  (`GregorianCalendar.getActualMaximum`: no 31 February, 29 February only in leap years, 30 April
  etc.). Month folder rows are only checked for length. The message names the entry's date, never
  its text: "The entry of 2021-03-14 in this backup is too long (titles can have up to 500
  characters, entries up to 200,000). Nothing was imported." / "This backup has an entry dated
  2021-02-31, which doesn't exist. Nothing was imported." (new `BackupException.Reason`s
  `ENTRY_TOO_LONG`, `INVALID_DATE` with `getDetail()`).
- `BackupViewModel` runs the check right after parsing (plain files: before the "Import N
  entries?" dialog; encrypted files: right after decryption).
- `DiaryBackup.read` stays a pure format check on purpose: export verification reads the file
  back with it, so a diary that already holds an over-long entry (possible before v5) can still be
  backed up. Such a backup is refused on import with the message above; the user can shorten the
  entry and export again. Rejecting was preferred to silently truncating diary text.

### Counts (B6)
`countFolders(cb)` and `countEntries(cb)` on `DiaryRepository` and `AppViewModel`
(`ResultCallback<Integer>`, main thread): plain `COUNT(*)`. `countEntries` counts every row that
is not a month folder, including orphans and rows with a null group, so "Delete all data" names
everything that is stored.

### Same-day order of pre-v5 entries (B10 follow-up)
Pre-v5 rows all have `created_at` 0. The preview/search/stats queries now break ties with
`rowid` (insertion order) instead of the id text, which is the order v4 showed them in. Imports
(file order = old rowid order, since export now reads `ORDER BY rowid`) and month undo
(`getFolderRowsNow ... ORDER BY rowid`) keep it. `EntryPreview.rowId` (new, `row_id` column) lets
`EntryDateComparator.PREVIEWS` apply the same order in memory. The `DiaryEntry` comparator has no
rowid and still falls back to the id; prefer the preview queries.

### Export count (B11)
`exportEntries` reports the number of day entries (month folders are not counted); the toast reads
"Backup saved (N entries)".

### Delete all data, hardened
`deleteAll` deletes both tables in one transaction, then (outside it) runs
`PRAGMA wal_checkpoint(TRUNCATE)`, `VACUUM`, and `PRAGMA wal_checkpoint(TRUNCATE)` again (VACUUM
writes through the WAL). With `secure_delete` on, no deleted text is left in the database file,
its free pages, or the `-wal` file.

### Release build shrinking (I3)
`minifyEnabled true` and `shrinkResources true` for release. `proguard-rules.pro` keeps fragment
names and no-arg constructors (they are re-created by name after process death and named in
`nav_graph.xml`/`settings.xml`), safe-args `fromBundle`, and the Serializable members; and strips
`Log.v/d/i` from release builds. Room, lifecycle, navigation, preference and Material ship their
own consumer rules; AAPT2 generates the rest from the manifest, layouts and XML.

APK size (release, unsigned): **7.08 MB before** (no R8, with opencsv) → **2.53 MB** with R8 →
**2.52 MB** after also dropping opencsv. Verified by installing a release build (signed with the
debug key for testing only) on an emulator: first-run PIN, months, entries, view/edit, settings,
encrypted export + import, plain-CSV import with month merging, error messages, delete all,
re-lock.

### opencsv dropped
`DiaryBackup` writes and reads RFC 4180 CSV itself (`writeRecord`, `parseCsv`): every field
quoted, quotes doubled, `\n` line ends (the same bytes opencsv wrote); reading accepts quoted and
unquoted fields, `\n`/`\r\n`/`\r` line ends (kept as `\n` inside quotes, as before) and rejects
an unterminated quote or text after a closing quote. The existing backup tests pass unchanged;
new tests cover the edge cases. One dependency (and its commons-* transitive libraries) less.

### Logging
No `Log.d` or diary-revealing logs remain in WP-A files; the only log is
`ResultCallback.ignore()`'s warning with the exception type.

## README text (user-facing)
- **Importing merges months.** Importing a backup that has a month you already have now adds its
  entries to your existing month instead of creating a second card for it. Entries whose month was
  missing from a backup get their month back.
- **Safer imports.** Backups with impossible dates (like 31 February) or entries longer than the
  app allows (500 characters for a title, 200,000 for an entry) are refused with a message that
  names the date; nothing is imported.
- **"Delete all data" leaves nothing behind.** After deleting, the app compacts its database so
  the deleted text is not left in the database files.
- **Smaller app.** Release builds are shrunk and optimised.

## ARCHITECTURE notes
**Import planning.** `BackupViewModel` parses the whole file first (all-or-nothing) and checks
the import rules (`DiaryBackup.checkImportable`: lengths, real dates); then
`DiaryRepository.importEntries`, in one transaction, reads the existing month folders and ids and
asks `ImportPlanner` (pure Java) which rows to insert.
The planner maps every incoming month folder to a final folder (itself, an existing folder for the
same month/year, or an earlier one in the file), points each new entry at its folder's final
folder, and creates a folder for entries whose folder is missing. Existing rows are never changed
or replaced; the only writes are inserts with `OnConflictStrategy.IGNORE`.

**Ordering.** Entries are ordered by date, then `created_at`, then `rowid`. `rowid` is SQLite's
insertion order: for v5 rows it agrees with `created_at`; for older rows (`created_at` 0) it is
the order they were written in, which export, import and undo preserve.

**Delete all** is followed by a WAL checkpoint, `VACUUM` and another checkpoint on the
repository executor, so with `secure_delete` the deleted text survives neither in free pages nor
in the WAL.
