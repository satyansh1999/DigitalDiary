package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.WorkerThread;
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
 * <p>Threading: writes ({@code insert/update/delete/deleteFolder/deleteAll}) are queued on a
 * private single-thread executor, so they run off the main thread, in submission order, and
 * return immediately (fire-and-forget: callers get no completion or error signal). Reads return
 * Room {@link LiveData}, which Room queries on its own background executor.
 *
 * <p>Backup export/import ({@link #exportEntries}, {@link #importEntries}) run their file I/O
 * and DB work on the same executor, so they are ordered with earlier writes, and report back
 * through a {@link ResultCallback} on the main thread.
 */
public class DiaryRepository {
    /**
     * SQLite database file name. <b>Never change this again</b> without a migration that moves
     * the old file: Room would open a new, empty database and existing diaries would vanish.
     * (It was {@code digital_diary_table} under the old app ID; the new app ID is a fresh
     * install, so the name could be changed once without losing data.)
     */
    private static final String DATABASE_NAME = "digital_diary.db";
    private static DiaryRepository sInstance;
    private final DiaryEntryDAO mDiaryEntryDao;
    /** Serial background executor for all DB writes. */
    private final Executor mExecutor = Executors.newSingleThreadExecutor();
    /** Posts {@link ResultCallback} invocations back to the main thread. */
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    /** Result of an async operation, delivered on the main thread. */
    public interface ResultCallback<T> {
        @MainThread
        void onSuccess(T result);
        @MainThread
        void onError(Exception e);
    }

    /** Supplies the entries to import (e.g. reads and parses the backup file). Runs on the executor. */
    public interface BackupSource {
        @WorkerThread
        List<DiaryEntry> read() throws Exception;
    }

    /** Receives every row to export (e.g. writes the backup file). Runs on the executor. */
    public interface BackupSink {
        @WorkerThread
        void write(List<DiaryEntry> entries) throws Exception;
    }

    /** Outcome of {@link #importEntries}. */
    public static final class ImportResult {
        /** Rows inserted. */
        public final int added;
        /** Rows skipped because a row with the same id already existed. */
        public final int skipped;

        ImportResult(int added, int skipped) {
            this.added = added;
            this.skipped = skipped;
        }
    }

    private DiaryRepository(Context context) {
        // No .addMigrations(...) yet: see DiaryRoomDatabase before changing the schema.
        DiaryRoomDatabase db
                = Room.databaseBuilder(context.getApplicationContext(),
                DiaryRoomDatabase.class,
                DATABASE_NAME).build();
        mDiaryEntryDao = db.diaryEntryDao();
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

    /** @return LiveData of the day entries inside month folder {@code folderId} (unsorted). */
    public LiveData<List<DiaryEntry>> getEntriesInFolder(UUID folderId) {
        return mDiaryEntryDao.getEntriesInFolder(folderId);
    }

    /** @return LiveData of every row (folders and day entries). */
    public LiveData<List<DiaryEntry>> getAllEntries() {
        return mDiaryEntryDao.getAllEntries();
    }

    /** @return LiveData of all month folders (rows whose group is {@link DiaryEntry#FOLDER_GROUP}). */
    public LiveData<List<DiaryEntry>> getAllFolders() {
        return mDiaryEntryDao.getAllFolders(DiaryEntry.FOLDER_GROUP);
    }

    /**
     * @return LiveData of all month folders with their entry counts, newest first. See
     *         {@link DiaryEntryDAO#getFolderSummaries}.
     */
    public LiveData<List<FolderSummary>> getFolderSummaries() {
        return mDiaryEntryDao.getFolderSummaries(DiaryEntry.FOLDER_GROUP);
    }

    /** Deletes month folder {@code folderId} and all of its day entries on the background executor. */
    public void deleteFolder(UUID folderId) {
        mExecutor.execute(() -> mDiaryEntryDao.deleteFolder(folderId));
    }

    /** Deletes every row on the background executor. Irreversible. */
    public void deleteAll() {
        mExecutor.execute(mDiaryEntryDao::deleteAll);
    }

    /**
     * Backup export: on the background executor, reads every row once
     * ({@link DiaryEntryDAO#getAllEntriesNow()}) and hands it to {@code sink}. {@code callback}
     * then receives the number of rows exported, or the exception thrown by the read or the sink,
     * on the main thread.
     */
    public void exportEntries(BackupSink sink, ResultCallback<Integer> callback) {
        mExecutor.execute(() -> {
            try {
                List<DiaryEntry> entries = mDiaryEntryDao.getAllEntriesNow();
                sink.write(entries);
                postSuccess(callback, entries.size());
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    /**
     * Backup import: on the background executor, gets all entries from {@code source} first
     * (so a parse error imports nothing), then inserts them in one transaction with
     * {@link DiaryEntryDAO#insertAllIgnoringConflicts(List)}: rows whose id already exists are
     * kept as they are and counted as skipped. {@code callback} receives the counts, or the
     * exception from {@code source} or the DB, on the main thread.
     */
    public void importEntries(BackupSource source, ResultCallback<ImportResult> callback) {
        mExecutor.execute(() -> {
            try {
                List<DiaryEntry> entries = source.read();
                int added = 0;
                if (!entries.isEmpty()) {
                    for (Long rowId : mDiaryEntryDao.insertAllIgnoringConflicts(entries)) {
                        if (rowId != null && rowId != -1L) added++;
                    }
                }
                postSuccess(callback, new ImportResult(added, entries.size() - added));
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    private <T> void postSuccess(ResultCallback<T> callback, T result) {
        mMainHandler.post(() -> callback.onSuccess(result));
    }

    private <T> void postError(ResultCallback<T> callback, Exception e) {
        mMainHandler.post(() -> callback.onError(e));
    }
}