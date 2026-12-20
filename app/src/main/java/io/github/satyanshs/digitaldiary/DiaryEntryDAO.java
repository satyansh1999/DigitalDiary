package io.github.satyanshs.digitaldiary;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.util.List;
import java.util.UUID;

/**
 * Room Data Access Object for {@code diary_table} ({@link DiaryEntry}).
 *
 * <p>Layer: {@link DiaryEntry} &rarr; <b>DAO</b> &rarr; {@link DiaryRoomDatabase} &rarr;
 * {@link DiaryRepository} &rarr; {@link AppViewModel} &rarr; UI. Room generates the
 * implementation at compile time ({@code DiaryEntryDAO_Impl}).
 *
 * <p>Threading: the {@link LiveData}-returning queries are run by Room on its own background
 * executor and delivered on the main thread. The {@code void} write methods are blocking and
 * must NOT be called on the main thread; {@link DiaryRepository} runs them on its executor.
 *
 * <p>Ordering: {@link #getFolderSummaries} is newest month first; the preview/search queries
 * order in SQL (documented on each); the full-row queries are unordered and the UI sorts them with
 * {@link EntryDateComparator} (year, month, day, then {@code created_at}, then id).
 *
 * <p>Day-entry queries exclude month folders with {@code `group` != :folderGroup}; callers (the
 * repository) always pass {@link DiaryEntry#FOLDER_GROUP}. Months are 0-based everywhere.
 *
 * <p>Also holds the queries of {@code entry_draft} ({@link EntryDraft}).
 */
@Dao
public interface DiaryEntryDAO {
    /** Columns of an {@link EntryPreview}, selected from {@code diary_table}. */
    String PREVIEW_COLUMNS = "id, `group`, `desc` AS title, substr(text, 1, 300) AS preview,"
            + " year, month, day, favorite, mood, created_at, rowid AS row_id";

    /**
     * Order of preview queries, oldest first. Entries on the same day are ordered by
     * {@code created_at} (B10), then by {@code rowid}, the insertion order: rows from before v5
     * all have {@code created_at} 0 and so keep the order they were written in (as in v4).
     * Imports and undo insert rows in their original order, so they keep it too.
     */
    String DATE_ORDER_ASC = " ORDER BY year, month, day, created_at, rowid";

    /** Newest first (the reverse of {@link #DATE_ORDER_ASC}). */
    String DATE_ORDER_DESC = " ORDER BY year DESC, month DESC, day DESC, created_at DESC, rowid DESC";

    // --- diary_table writes ---------------------------------------------------------------------

    /**
     * Inserts a new row. Uses Room's default conflict strategy (ABORT), so inserting an
     * existing {@code id} throws {@code SQLiteConstraintException}. Only used for freshly
     * created rows (random ids) and single-row undo; imports use
     * {@link #insertAllIgnoringConflicts(List)}.
     */
    @Insert
    void insert(DiaryEntry entry);

    /**
     * Inserts all rows in one transaction, skipping (not replacing) any row whose {@code id}
     * already exists, so existing data is never overwritten. Used by backup import and by
     * {@link DiaryRepository#restore} (undo of a month delete).
     *
     * @return one row id per input entry, in order; {@code -1} for each entry that was skipped
     *         because its id already existed
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    List<Long> insertAllIgnoringConflicts(List<DiaryEntry> entries);

    /** Updates the row with the same primary key. @return rows updated (0 if it no longer exists). */
    @Update
    int update(DiaryEntry entry);

    /** Deletes the row with the same primary key. Does not touch child day entries. @return rows deleted. */
    @Delete
    int delete(DiaryEntry entry);

    /** Sets the star of one row without touching anything else. @return rows updated (0 or 1). */
    @Query("UPDATE diary_table SET favorite = :favorite WHERE id = :id")
    int setFavorite(UUID id, boolean favorite);

    /**
     * Deletes a month folder <i>and</i> every day entry inside it: removes the row whose
     * {@code id} is {@code folderId} plus all rows whose {@code group} column is {@code folderId}.
     *
     * @return rows deleted
     */
    @Query("Delete from diary_table where `group`=(:folderId) or `id`=(:folderId)")
    int deleteFolder(UUID folderId);

    /** Deletes every row in the table. Irreversible. */
    @Query("Delete from diary_table")
    void deleteAll();

    /**
     * Blocking: the month folder row {@code folderId} and all of its day entries (full rows), as
     * deleted by {@link #deleteFolder(UUID)}.
     */
    @Query("SELECT * from diary_table where `group`=(:folderId) or `id`=(:folderId) ORDER BY rowid")
    List<DiaryEntry> getFolderRowsNow(UUID folderId);

    /**
     * In one transaction: reads the folder and its entries, deletes them (and the drafts of that
     * month), and returns the deleted rows so they can be restored for undo.
     */
    @Transaction
    default List<DiaryEntry> deleteFolderReturningRows(UUID folderId) {
        List<DiaryEntry> rows = getFolderRowsNow(folderId);
        deleteFolder(folderId);
        deleteDraftsInFolder(folderId);
        return rows;
    }

    // --- diary_table reads ----------------------------------------------------------------------

    /** Observes a single row by id; emits {@code null} if it does not exist (or is deleted). */
    @Query("SELECT * from diary_table WHERE id=(:id)")
    LiveData<DiaryEntry> getEntry(java.util.UUID id);

    /** Blocking read of one row by id, or null. */
    @Query("SELECT * from diary_table WHERE id=(:id)")
    DiaryEntry getEntryNow(UUID id);

    /** Observes all day entries belonging to the month folder {@code folderId} (unordered, full rows). */
    @Query("SELECT * from diary_table where `group`=(:folderId)")
    LiveData<List<DiaryEntry>> getEntriesInFolder(UUID folderId);

    /**
     * Observes previews of the day entries in month folder {@code folderId}, oldest first
     * (year, month, day, created_at, id).
     */
    @Query("SELECT " + PREVIEW_COLUMNS + " FROM diary_table WHERE `group` = :folderId"
            + DATE_ORDER_ASC)
    LiveData<List<EntryPreview>> getEntryPreviewsInFolder(UUID folderId);

    /**
     * Observes all month folders. Callers pass the sentinel {@link DiaryEntry#FOLDER_GROUP}, so
     * this is functionally the same query as {@link #getEntriesInFolder(UUID)}.
     */
    @Query("SELECT * From diary_table where `group`=(:folderGroup)")
    LiveData<List<DiaryEntry>> getAllFolders(UUID folderGroup);

    /**
     * Observes all month folders, newest first (year, then month, descending), each with the
     * number of day entries in it. Used by the home list and Settings ("Delete all data" counts).
     * Callers pass the sentinel {@link DiaryEntry#FOLDER_GROUP}.
     */
    @Query("SELECT f.*, (SELECT COUNT(*) FROM diary_table e WHERE e.`group` = f.id) AS entryCount"
            + " FROM diary_table f WHERE f.`group` = (:folderGroup)"
            + " ORDER BY f.year DESC, f.month DESC")
    LiveData<List<FolderSummary>> getFolderSummaries(UUID folderGroup);

    /** Observes every row in the table (folders and day entries). */
    @Query("SELECT * from diary_table")
    LiveData<List<DiaryEntry>> getAllEntries();

    /**
     * One-shot, blocking read of every row (folders and day entries). Used by backup export.
     * Must not be called on the main thread (Room throws if it is).
     */
    @Query("SELECT * from diary_table ORDER BY rowid")
    List<DiaryEntry> getAllEntriesNow();

    /** Blocking: every month folder (callers pass {@link DiaryEntry#FOLDER_GROUP}). */
    @Query("SELECT * FROM diary_table WHERE `group` = :folderGroup")
    List<DiaryEntry> getAllFoldersNow(UUID folderGroup);

    /** Blocking: the id of every row. Used by backup import. */
    @Query("SELECT id FROM diary_table")
    List<UUID> getAllIdsNow();

    /** Blocking: number of month folders (callers pass {@link DiaryEntry#FOLDER_GROUP}). */
    @Query("SELECT COUNT(*) FROM diary_table WHERE `group` = :folderGroup")
    int countFoldersNow(UUID folderGroup);

    /**
     * Blocking: number of rows that are not month folders, i.e. every day entry, including any
     * whose folder is missing or whose group is null (they are still stored, so "Delete all"
     * must count them).
     */
    @Query("SELECT COUNT(*) FROM diary_table WHERE `group` IS NULL OR `group` != :folderGroup")
    int countEntriesNow(UUID folderGroup);

    /**
     * Blocking: number of day entries dated {@code year}-{@code month}-{@code day} (month
     * 0-based), whatever month folder they are in. Used by the daily writing reminder.
     */
    @Query("SELECT COUNT(*) FROM diary_table WHERE year = :year AND month = :month AND day = :day"
        + " AND (`group` IS NULL OR `group` != :folderGroup)")
    int countEntriesOnDayNow(int year, int month, int day, UUID folderGroup);

    /**
     * Observes previews of the day entries whose title or text contains {@code pattern}
     * ({@code LIKE ... ESCAPE '\'}; build it with {@link SearchQuery#containsPattern}), newest
     * first. {@code mood}/{@code year} null means "any"; {@code favoritesOnly} false means "any".
     */
    @Query("SELECT " + PREVIEW_COLUMNS + " FROM diary_table"
            + " WHERE `group` != :folderGroup"
            + " AND (ifnull(`desc`, '') LIKE :pattern ESCAPE '\\'"
            + " OR ifnull(text, '') LIKE :pattern ESCAPE '\\')"
            + " AND (:favoritesOnly = 0 OR favorite = 1)"
            + " AND (:mood IS NULL OR mood = :mood)"
            + " AND (:year IS NULL OR year = :year)"
            + DATE_ORDER_DESC)
    LiveData<List<EntryPreview>> search(String pattern, boolean favoritesOnly, Integer mood,
                                        Integer year, UUID folderGroup);

    /**
     * Observes previews of the day entries dated {@code day}/{@code month} (0-based) in years
     * before {@code currentYear}, newest year first.
     */
    @Query("SELECT " + PREVIEW_COLUMNS + " FROM diary_table"
            + " WHERE `group` != :folderGroup AND month = :month AND day = :day"
            + " AND year < :currentYear" + DATE_ORDER_DESC)
    LiveData<List<EntryPreview>> onThisDay(int month, int day, int currentYear, UUID folderGroup);

    /**
     * Observes the distinct days (1-31, ascending) of {@code month} (0-based) of {@code year}
     * that have at least one day entry, by entry date, whatever folder the entry is in.
     */
    @Query("SELECT DISTINCT day FROM diary_table"
            + " WHERE `group` != :folderGroup AND year = :year AND month = :month ORDER BY day")
    LiveData<List<Integer>> entryDaysInMonth(int year, int month, UUID folderGroup);

    /** Observes one {@link EntryStat} per day entry, oldest first. */
    @Query("SELECT year, month, day, mood, favorite, created_at,"
            + " length(ifnull(text, '')) AS char_count,"
            + " CASE WHEN length(trim(ifnull(text, ''))) = 0 THEN 0"
            + " ELSE length(trim(text)) - length(replace(replace(trim(text), ' ', ''),"
            + " char(10), '')) + 1 END AS word_count"
            + " FROM diary_table WHERE `group` != :folderGroup" + DATE_ORDER_ASC)
    LiveData<List<EntryStat>> statsRows(UUID folderGroup);

    // --- entry_draft ----------------------------------------------------------------------------

    /** Inserts or replaces the draft with the same {@code draft_key}. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertDraft(EntryDraft draft);

    /** Blocking read of the draft with {@code key} ({@link EntryDraft#keyFor}), or null. */
    @Query("SELECT * FROM entry_draft WHERE draft_key = :key")
    EntryDraft getDraftNow(String key);

    /** Blocking read of the most recently saved draft, or null if there is none. */
    @Query("SELECT * FROM entry_draft ORDER BY updated_at DESC LIMIT 1")
    EntryDraft getLatestDraftNow();

    /** Deletes the draft with {@code key}. */
    @Query("DELETE FROM entry_draft WHERE draft_key = :key")
    void deleteDraft(String key);

    /** Deletes the drafts of an existing entry. */
    @Query("DELETE FROM entry_draft WHERE entry_id = :entryId")
    void deleteDraftsForEntry(UUID entryId);

    /** Deletes every draft of month folder {@code folderId}. */
    @Query("DELETE FROM entry_draft WHERE folder_id = :folderId")
    void deleteDraftsInFolder(UUID folderId);

    /** Deletes every draft. */
    @Query("DELETE FROM entry_draft")
    void deleteAllDrafts();

    /** Deletes every row of both tables in one transaction ("Delete all data"). */
    @Transaction
    default void deleteEverything() {
        deleteAll();
        deleteAllDrafts();
    }
}
