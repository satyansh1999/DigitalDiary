package androidsamples.java.DigitalDiary;

import android.content.Context;

import androidx.lifecycle.LiveData;
import androidx.room.Room;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Process-wide singleton that owns the Room database and is the only class that talks to
 * {@link DiaryEntryDAO}.
 *
 * <p>Layer: {@link DiaryEntry} &rarr; {@link DiaryEntryDAO} &rarr; {@link DiaryRoomDatabase}
 * &rarr; <b>Repository</b> &rarr; {@link AppViewModel} &rarr; Fragments/Activities.
 *
 * <p>Lifecycle: {@link DiaryApplication#onCreate()} calls {@link #init(Context)} once at process
 * start; everything else uses {@link #getInstance()}.
 *
 * <p>Threading: writes ({@code insert/update/delete/deleteGroup/deleteAll}) are queued on a
 * private single-thread executor, so they run off the main thread, in submission order, and
 * return immediately (fire-and-forget: callers get no completion or error signal). Reads return
 * Room {@link LiveData}, which Room queries on its own background executor.
 */
public class DiaryRepository {
    /** SQLite database <i>file</i> name (despite the "_table" suffix). Changing it orphans existing data. */
    private static final String DATABASE_NAME = "digital_diary_table";
    private static DiaryRepository sInstance;
    private final DiaryEntryDAO mDiaryEntryDao;
    /** Serial background executor for all DB writes. */
    private final Executor mExecutor = Executors.newSingleThreadExecutor();

    private DiaryRepository(Context context) {
        // No .addMigrations(...) yet: see DiaryRoomDatabase before changing the schema.
        DiaryRoomDatabase db
                = Room.databaseBuilder(context.getApplicationContext(),
                DiaryRoomDatabase.class,
                DATABASE_NAME).build();
        mDiaryEntryDao = db.journalEntryDao();
    }

    /**
     * Creates the singleton (and the Room database builder) if it does not exist yet.
     * Called from {@link DiaryApplication#onCreate()}. Not synchronized; only call from the
     * main thread.
     */
    public static void init(Context context) {
        if (sInstance == null) sInstance = new DiaryRepository(context);
    }

    /**
     * @return the singleton.
     * @throws IllegalStateException if {@link #init(Context)} has not been called (e.g. if the
     *         manifest stops using {@link DiaryApplication}).
     */
    public static DiaryRepository getInstance() {
        if (sInstance == null)
            throw new IllegalStateException("Repository must be initialized");
        return sInstance;
    }

    /** Inserts {@code entry} on the background executor. See {@link DiaryEntryDAO#insert}. */
    public void insert(DiaryEntry entry) {
        mExecutor.execute(() -> mDiaryEntryDao.insert(entry));
    }

    /** Updates {@code entry} on the background executor. */
    public void update(DiaryEntry entry) {
        mExecutor.execute(() -> mDiaryEntryDao.update(entry));
    }

    /** Deletes a single row on the background executor (does not cascade to child entries). */
    public void delete(DiaryEntry entry) {
        mExecutor.execute(() -> mDiaryEntryDao.delete(entry));
    }

    /** @return LiveData of one row by id (emits {@code null} if missing). */
    public LiveData<DiaryEntry> getEntry(java.util.UUID id) {
        return mDiaryEntryDao.getEntry(id);
    }

    /** @return LiveData of the day entries inside month folder {@code grp} (unsorted). */
    public LiveData<List<DiaryEntry>> getAllEntriesOfGroup(UUID grp) {
        return mDiaryEntryDao.getAllEntriesOfGroup(grp);
    }

    /** @return LiveData of every row (folders and day entries), used for CSV export. */
    public LiveData<List<DiaryEntry>> getAllEntries() {
        return mDiaryEntryDao.getAllEntries();
    }

    /** @return LiveData of all month folders (rows whose group is the sentinel {@link MainActivity#grp}). */
    // NOTE: the data layer depends on a static field of the UI layer (MainActivity.grp). The
    //  sentinel would be better as a constant on DiaryEntry or here.
    public LiveData<List<DiaryEntry>> getAllGroups() {
        return mDiaryEntryDao.getAllGroups(MainActivity.grp);
    }

    /** Deletes month folder {@code grp} and all of its day entries on the background executor. */
    public void deleteGroup(UUID grp) {
        mExecutor.execute(() -> mDiaryEntryDao.deleteGroup(grp));
    }

    /** Deletes every row on the background executor. Irreversible. */
    public void deleteAll() {
        mExecutor.execute(mDiaryEntryDao::deleteAll);
    }
}