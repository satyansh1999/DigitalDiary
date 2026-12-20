# v5.0 data layer (WP-A phase 0)

Contracts that WP-B (Writing), WP-C (Discover) and WP-D (Protect & settings) code against.
Only WP-A edits the database, DAO, repository, `AppViewModel`, `nav_graph.xml` and
`app/build.gradle`. Months are **0-based** everywhere (0 = January).

## Schema v2

`diary_table` (`DiaryEntry`): v1 columns `id` TEXT PK, `group` TEXT, `text`, `desc`, `day`,
`month`, `year`, plus

| Column | Type | Meaning |
|---|---|---|
| `created_at` | INTEGER NOT NULL DEFAULT 0 | first insert, epoch ms; 0 = unknown (pre-v5 rows) |
| `updated_at` | INTEGER NOT NULL DEFAULT 0 | last insert/update, epoch ms; 0 = unknown |
| `favorite` | INTEGER NOT NULL DEFAULT 0 | starred (0/1) |
| `mood` | INTEGER NULL | 1-5 (`DiaryEntry.MOOD_MIN..MOOD_MAX`) or null |

Index `index_diary_table_group` on `group`. Accessors: `get/setCreatedAt`, `get/setUpdatedAt`,
`isFavorite/setFavorite`, `getMood/setMood(Integer)` (throws on out-of-range),
`DiaryEntry.isValidMood(int)`, `isFolder()`.

`entry_draft` (`EntryDraft`, public fields): `key` (`draft_key` PK), `folderId`, `entryId`
(null = new entry), `title`, `text`, `year`, `month`, `day`, `mood`, `favorite`, `updatedAt`.
One draft per editor target: key = `EntryDraft.keyFor(folderId, entryId)` =
`"<folderId>/<entryId>"` or `"<folderId>/new"`. Create with `new EntryDraft(folderId, entryId)`.
Drafts are never backed up; they are deleted with their entry, their month and by "Delete all".

Migration `Migrations.MIGRATION_1_2` (registered via `Migrations.ALL`); schemas in
`app/schemas/`. `PRAGMA secure_delete = ON` on open (`DiaryRoomDatabase.SECURE_DELETE`).

## Repository / AppViewModel API

`AppViewModel` mirrors `DiaryRepository` (same names and signatures). Callbacks are
`DiaryRepository.ResultCallback<T>` (`onSuccess(T)`, `onError(Exception)`), always on the main
thread; executor exceptions never crash the app. `ResultCallback.ignore()` logs only the type.
Callbacks are not cancelled with the ViewModel: check `isAdded()` before touching views.

Writes (each also has a fire-and-forget overload without the callback, except `setFavorite`,
`deleteFolderForUndo`, `restore`):

```java
void insert(DiaryEntry e, ResultCallback<DiaryEntry> cb)    // stamps created_at/updated_at if 0
void update(DiaryEntry e, ResultCallback<Boolean> cb)       // sets updated_at; false = row gone
void delete(DiaryEntry e, ResultCallback<Boolean> cb)       // also deletes its drafts
void setFavorite(UUID entryId, boolean fav, ResultCallback<Boolean> cb) // false = row gone; updated_at unchanged
void deleteFolder(UUID folderId, ResultCallback<Integer> cb)            // rows deleted; drafts too
void deleteFolderForUndo(UUID folderId, ResultCallback<List<DiaryEntry>> cb) // deleted rows (folder + entries)
void restore(List<DiaryEntry> rows, ResultCallback<Integer> cb)         // one transaction, never overwrites
void deleteAll(ResultCallback<Void> cb)                                 // package-private in AppViewModel
```

Mood is set with `entry.setMood(...)` + `update`.

Drafts:

```java
void saveDraft(EntryDraft d)                         // (+ overload with ResultCallback<Void> in the repository)
void getDraft(UUID folderId, @Nullable UUID entryId, ResultCallback<EntryDraft> cb) // null if none
void getLatestDraft(ResultCallback<EntryDraft> cb)   // most recent of any target, or null
void clearDraft(UUID folderId, @Nullable UUID entryId)
```

Reads (Room `LiveData`, only day entries, never month folders):

```java
LiveData<List<EntryPreview>> getEntryPreviewsInFolder(UUID folderId) // oldest first, tie-break created_at, id
LiveData<List<EntryPreview>> search(@Nullable String query, @Nullable SearchFilter filter) // newest first
LiveData<List<EntryPreview>> onThisDay(int month, int day, int currentYear) // earlier years, newest first
LiveData<List<Integer>>      entryDaysInMonth(int year, int month)  // distinct days with entries, any folder
LiveData<List<EntryStat>>    statsRows()                            // oldest first, no text
```

Existing reads are unchanged: `getEntry(UUID)`, `getEntriesInFolder(UUID)`, `getAllFolders()`,
`getFolderSummaries()`, `getAllEntries()`.

POJOs (public fields):

- `EntryPreview`: `UUID id`, `UUID group`, `String title`, `String preview` (first
  `EntryPreview.PREVIEW_LENGTH` = 300 chars), `int year, month, day`, `boolean favorite`,
  `Integer mood`, `long createdAt`.
- `EntryStat`: `int year, month, day`, `Integer mood`, `int charCount` (`length(text)`),
  `int wordCount` (approximate: spaces + line breaks in the trimmed text + 1), `boolean favorite`,
  `long createdAt`.
- `SearchFilter` (immutable): `SearchFilter.NONE`, `withFavoritesOnly(boolean)`,
  `withMood(Integer)`, `withYear(Integer)`, `isEmpty()`; fields `favoritesOnly`, `mood`, `year`.
- `SearchQuery.escapeLike(String)` / `containsPattern(String)`: `LIKE ... ESCAPE '\'`; `%`, `_`
  and `\` match literally; blank query matches everything. Case-insensitive for ASCII only.
- `EntryDateComparator` (for `DiaryEntry`) and `EntryDateComparator.PREVIEWS`: year, month,
  day, created_at, then id text.

## Shared UI helpers

`ConfirmDialogFragment` (rotation-safe, secure window, Material; result via Fragment Result API):

```java
getChildFragmentManager().setFragmentResultListener(KEY, this, (k, result) -> {
  if (ConfirmDialogFragment.isConfirmed(result)) {
    Bundle p = ConfirmDialogFragment.payload(result); ...
  }
});
ConfirmDialogFragment.builder(KEY)
    .title(R.string.x)              // or title(CharSequence)
    .message(R.string.y)            // or message(CharSequence)
    .positiveButton(R.string.action_delete)  // default OK
    .negativeButton(R.string.action_cancel)  // default Cancel
    .destructive(true)              // red positive button
    .payload(bundle)                // handed back unchanged
    .show(getChildFragmentManager(), "tag"); // false if already showing / state saved
```

Negative, Back and outside taps deliver `isConfirmed == false`. Listen on the same
FragmentManager you show with.

`PrivacyPrefs` (default SharedPreferences; `PrivacyPrefs.get(context)`):

| Key | Type | Default | API |
|---|---|---|---|
| `keyboard_learning_off` | boolean | true | `isKeyboardLearningOff()`, `setKeyboardLearningOff(boolean)` |
| `last_backup_at` | long epoch ms | 0 = never | `getLastBackupAt()`, `setLastBackupAt(long)`, `daysSinceLastBackup(now)` (-1 = never) |
| `backup_reminder_days` | int, stored as String | 30 (0 = off) | `getBackupReminderDays()`, `setBackupReminderDays(int)` |
| `launcher_alias` | String | `"default"` | `getLauncherAlias()`, `setLauncherAlias(String)` |

Pure rule: `PrivacyPrefs.isBackupDue(lastBackupAt, reminderDays, now)` and
`isBackupDue(now)`. `BackupViewModel` sets `last_backup_at` after an export is written and
verified.

## Navigation (safe-args)

| From | Action | To | Args |
|---|---|---|---|
| monthFragment | `openSearchAction` | searchFragment | `query` (String?, default null) |
| monthFragment | `openCalendarAction` | calendarFragment | `year`, `month` (int, default -1 = current) |
| monthFragment | `openStatsAction` | statsFragment | - |
| monthFragment | `viewEntryAction` | dayViewFragment | `entryId` |
| searchFragment | `viewEntryAction` | dayViewFragment | `entryId` |
| calendarFragment | `viewEntryAction` | dayViewFragment | `entryId` |
| calendarFragment | `openMonthAction` | dayFragment | `folderId` |
| calendarFragment | `addEntryAction` | dayEditFragment | `folderId`, `entryId` (null), `day` |
| dayViewFragment | `searchTagAction` | searchFragment | `query` |

New optional argument `dayEditFragment.day` (int, default 0 = usual default date). Stub classes
`SearchFragment`, `CalendarFragment`, `StatsFragment` with `fragment_search.xml`,
`fragment_calendar.xml`, `fragment_stats.xml` are WP-C's to replace (keep the class names).
Titles `title_search`, `title_calendar`, `title_stats` are in `strings_data.xml`.

## Backup payload header v2

```
"day","month","year","id","group","desc","text","created_at","updated_at","favorite","mood"
```

`favorite` is `0`/`1`, `mood` empty or `1`-`5`, timestamps integers >= 0. The v2.0-v4.0 header
(first seven columns) and legacy `==>>` files are still read, with default values for the new
columns. Drafts are not backed up.

## Strings

`strings_data.xml` (WP-A), `strings_writing.xml` (WP-B), `strings_discover.xml` (WP-C),
`strings_protect.xml` (WP-D).
