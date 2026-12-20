package io.github.satyanshs.digitaldiary;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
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
 * <p>Only {@link #getFolderSummaries} has an {@code ORDER BY} (newest month first); the UI
 * sorts the other results with {@link EntryDateComparator} (year, month, day ascending).
 */
@Dao
public interface DiaryEntryDAO {
    /**
     * Inserts a new row. Uses Room's default conflict strategy (ABORT), so inserting an
     * existing {@code id} throws {@code SQLiteConstraintException}. Only used for freshly
     * created rows (random ids); imports use {@link #insertAllIgnoringConflicts(List)}.
     */
    @Insert
    void insert(DiaryEntry entry);

    /**
     * Inserts all rows in one transaction, skipping (not replacing) any row whose {@code id}
     * already exists, so existing data is never overwritten. Used by backup import.
     *
     * @return one row id per input entry, in order; {@code -1} for each entry that was skipped
     *         because its id already existed
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    List<Long> insertAllIgnoringConflicts(List<DiaryEntry> entries);

    /** Updates the row with the same primary key; no-op if it does not exist. */
    @Update
    void update(DiaryEntry entry);

    /** Deletes the row with the same primary key. Does not touch child day entries. */
    @Delete
    void delete(DiaryEntry entry);

    /** Observes a single row by id; emits {@code null} if it does not exist (or is deleted). */
    @Query("SELECT * from diary_table WHERE id=(:id)")
    LiveData<DiaryEntry> getEntry(java.util.UUID id);

    /** Observes all day entries belonging to the month folder {@code folderId} (unordered). */
    @Query("SELECT * from diary_table where `group`=(:folderId)")
    LiveData<List<DiaryEntry>> getEntriesInFolder(UUID folderId);

    /**
     * Observes all month folders. Callers pass the sentinel {@link DiaryEntry#FOLDER_GROUP}, so
     * this is functionally the same query as {@link #getEntriesInFolder(UUID)}.
     */
    @Query("SELECT * From diary_table where `group`=(:folderGroup)")
    LiveData<List<DiaryEntry>> getAllFolders(UUID folderGroup);

    /**
     * Deletes a month folder <i>and</i> every day entry inside it: removes the row whose
     * {@code id} is {@code folderId} plus all rows whose {@code group} column is {@code folderId}.
     */
    @Query("Delete from diary_table where `group`=(:folderId) or `id`=(:folderId)")
    void deleteFolder(UUID folderId);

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
    @Query("SELECT * from diary_table")
    List<DiaryEntry> getAllEntriesNow();

    /** Deletes every row in the table. Irreversible. */
    @Query("Delete from diary_table")
    void deleteAll();
}
