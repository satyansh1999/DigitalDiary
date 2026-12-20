package androidsamples.java.DigitalDiary;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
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
 * <p>None of the queries has an {@code ORDER BY}; the UI sorts results with
 * {@link entryCompare} (year, month, day ascending).
 */
@Dao
public interface DiaryEntryDAO {
    /**
     * Inserts a new row. Uses Room's default conflict strategy (ABORT), so inserting an
     * existing {@code id} throws {@code SQLiteConstraintException}.
     */
    // TODO: CSV import re-inserts rows with their original ids; importing data that already
    //  exists throws on the repository executor thread and crashes the app. Consider
    //  @Insert(onConflict = OnConflictStrategy.REPLACE or IGNORE).
    @Insert
    void insert(DiaryEntry entry);

    /** Updates the row with the same primary key; no-op if it does not exist. */
    @Update
    void update(DiaryEntry entry);

    /** Deletes the row with the same primary key. Does not touch child day entries. */
    @Delete
    void delete(DiaryEntry entry);

    /** Observes a single row by id; emits {@code null} if it does not exist (or is deleted). */
    @Query("SELECT * from diary_table WHERE id=(:id)")
    LiveData<DiaryEntry> getEntry(java.util.UUID id);

    /** Observes all day entries belonging to the month folder {@code group} (unordered). */
    @Query("SELECT * from diary_table where `group`=(:group)")
    LiveData<List<DiaryEntry>> getAllEntriesOfGroup(UUID group);

    /**
     * Observes all month folders. Callers pass the sentinel {@link MainActivity#grp}, so this
     * is functionally the same query as {@link #getAllEntriesOfGroup(UUID)}.
     */
    @Query("SELECT * From diary_table where `group`=(:grp)")
    LiveData<List<DiaryEntry>> getAllGroups(UUID grp);

    /**
     * Deletes a month folder <i>and</i> every day entry inside it: removes the row whose
     * {@code id} is {@code group} plus all rows whose {@code group} column is {@code group}.
     */
    @Query("Delete from diary_table where `group`=(:group) or `id`=(:group)")
    void deleteGroup(UUID group);

    /** Observes every row in the table (folders and day entries). Used by CSV export. */
    @Query("SELECT * from diary_table")
    LiveData<List<DiaryEntry>> getAllEntries();

    /** Deletes every row in the table. Irreversible. */
    @Query("Delete from diary_table")
    void deleteAll();
}
