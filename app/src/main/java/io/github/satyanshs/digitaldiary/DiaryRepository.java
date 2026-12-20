package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import android.util.Log;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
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
 * <p>Threading: every write (and the one-shot draft reads) is queued on a private
 * single-thread executor, so it runs off the main thread, in submission order, and returns
 * immediately. Each has an overload taking a {@link ResultCallback}, which receives the result or
 * the exception <b>on the main thread</b>. Exceptions on the executor (e.g. disk full) are always
 * caught and never crash the app; the overloads without a callback use
 * {@link ResultCallback#ignore()}, which only logs the exception type. Reads return Room
 * {@link LiveData}, which Room queries on its own background executor and delivers on the main
 * thread.
 *
 * <p>Timestamps: {@link #insert} sets {@code created_at} and {@code updated_at} to now when
 * they are still 0 (an entry re-inserted by undo keeps its own); {@link #update} sets
 * {@code updated_at}. {@link #setFavorite} does not change {@code updated_at}.
 *
 * <p>Drafts ({@link EntryDraft}) are deleted together with their entry ({@link #delete}), their
 * month ({@link #deleteFolder}, {@link #deleteFolderForUndo}) and by {@link #deleteAll}.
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
    private static final String TAG = "DiaryRepository";
    private static DiaryRepository sInstance;
    private final DiaryRoomDatabase mDb;
    private final DiaryEntryDAO mDiaryEntryDao;
    /** Serial background executor for all DB writes. */
    private final Executor mExecutor;
    /** Posts {@link ResultCallback} invocations back to the main thread. */
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    /** Wall clock for the timestamps ({@link Clock#currentTimeMillis()} only). */
    private final Clock mClock;

    /**
     * Result of an async operation, delivered on the main thread: exactly one of the two methods
     * is called, once.
     */
    public interface ResultCallback<T> {
        @MainThread
        void onSuccess(T result);
        @MainThread
        void onError(Exception e);

        /**
         * @return a callback that ignores the result and logs only the type of a failure (never
         *     its message, which could contain diary text). For fire-and-forget writes.
         */
        @NonNull
        static <T> ResultCallback<T> ignore() {
            return new ResultCallback<T>() {
                @Override
                public void onSuccess(T result) {}

                @Override
                public void onError(Exception e) {
                    Log.w(TAG, "Database operation failed: " + e.getClass().getName());
                }
            };
        }
    }

    /** Work run on the executor by {@link #submit}. */
    private interface Work<T> {
        @WorkerThread
        T run() throws Exception;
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

    /** Outcome of {@link #importEntries}. Counts day entries and month folders separately. */
    public static final class ImportResult {
        /** Day entries inserted. */
        public final int added;
        /** Day entries skipped because an entry with the same id already existed. */
        public final int skipped;
        /**
         * Month folders of the file that were merged into a folder for the same month (one the
         * diary already had, or an earlier one in the same file) instead of being created (B3).
         */
        public final int monthsMerged;
        /** Month folders created (from the file, or for entries whose folder was missing). */
        public final int monthsCreated;

        ImportResult(int added, int skipped, int monthsMerged, int monthsCreated) {
            this.added = added;
            this.skipped = skipped;
            this.monthsMerged = monthsMerged;
            this.monthsCreated = monthsCreated;
        }
    }

    private DiaryRepository(Context context) {
        this(Room.databaseBuilder(context.getApplicationContext(),
                        DiaryRoomDatabase.class, DATABASE_NAME)
                        .addMigrations(Migrations.ALL)
                        .addCallback(DiaryRoomDatabase.SECURE_DELETE)
                        .build(),
                Executors.newSingleThreadExecutor(), SYSTEM_CLOCK);
    }

    /** For tests: a repository over {@code db} (e.g. in-memory), with its own executor and clock. */
    @VisibleForTesting
    DiaryRepository(@NonNull DiaryRoomDatabase db, @NonNull Executor executor,
                    @NonNull Clock clock) {
        mDb = db;
        mDiaryEntryDao = db.diaryEntryDao();
        mExecutor = executor;
        mClock = clock;
    }

    private static final Clock SYSTEM_CLOCK = new Clock() {
        @Override
        public long elapsedRealtime() {
            return android.os.SystemClock.elapsedRealtime();
        }

        @Override
        public long currentTimeMillis() {
            return System.currentTimeMillis();
        }
    };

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

    // --- Entry and folder writes -----------------------------------------------------------------

    /** Fire-and-forget {@link #insert(DiaryEntry, ResultCallback)}. */
    public void insert(DiaryEntry entry) {
        insert(entry, ResultCallback.ignore());
    }

    /**
     * Inserts a new row (day entry or month folder). Sets {@code created_at}/{@code updated_at}
     * to now if they are 0, before queuing. Fails (onError) if a row with the same id exists.
     *
     * @param callback receives the inserted entry
     */
    public void insert(@NonNull DiaryEntry entry, @NonNull ResultCallback<DiaryEntry> callback) {
        long now = mClock.currentTimeMillis();
        if (entry.getCreatedAt() == 0) entry.setCreatedAt(now);
        if (entry.getUpdatedAt() == 0) entry.setUpdatedAt(now);
        submit(() -> {
            mDiaryEntryDao.insert(entry);
            return entry;
        }, callback);
    }

    /** Fire-and-forget {@link #update(DiaryEntry, ResultCallback)}. */
    public void update(DiaryEntry entry) {
        update(entry, ResultCallback.ignore());
    }

    /**
     * Updates the row with {@code entry}'s id (all columns, including favourite and mood) and
     * sets {@code updated_at} to now.
     *
     * @param callback receives {@code true} if the row was updated, {@code false} if it no
     *     longer exists (deleted meanwhile; nothing was written)
     */
    public void update(@NonNull DiaryEntry entry, @NonNull ResultCallback<Boolean> callback) {
        entry.setUpdatedAt(mClock.currentTimeMillis());
        submit(() -> mDiaryEntryDao.update(entry) > 0, callback);
    }

    /** Fire-and-forget {@link #delete(DiaryEntry, ResultCallback)}. */
    public void delete(DiaryEntry entry) {
        delete(entry, ResultCallback.ignore());
    }

    /**
     * Deletes a single row and its drafts (does not cascade to the day entries of a folder; use
     * {@link #deleteFolder} for that).
     *
     * @param callback receives {@code true} if a row was deleted
     */
    public void delete(@NonNull DiaryEntry entry, @NonNull ResultCallback<Boolean> callback) {
        submit(() -> mDb.runInTransaction(() -> {
            mDiaryEntryDao.deleteDraftsForEntry(entry.getId());
            return mDiaryEntryDao.delete(entry) > 0;
        }), callback);
    }

    /**
     * Stars or un-stars the entry {@code entryId} (only the {@code favorite} column changes).
     *
     * @param callback receives {@code true} if the entry exists
     */
    public void setFavorite(@NonNull UUID entryId, boolean favorite,
                            @NonNull ResultCallback<Boolean> callback) {
        submit(() -> mDiaryEntryDao.setFavorite(entryId, favorite) > 0, callback);
    }

    /** Fire-and-forget {@link #deleteFolder(UUID, ResultCallback)}. */
    public void deleteFolder(UUID folderId) {
        deleteFolder(folderId, ResultCallback.ignore());
    }

    /**
     * Deletes month folder {@code folderId}, all of its day entries and their drafts.
     *
     * @param callback receives the number of rows deleted (folder + entries)
     */
    public void deleteFolder(@NonNull UUID folderId, @NonNull ResultCallback<Integer> callback) {
        submit(() -> mDb.runInTransaction(() -> {
            mDiaryEntryDao.deleteDraftsInFolder(folderId);
            return mDiaryEntryDao.deleteFolder(folderId);
        }), callback);
    }

    /**
     * Deletes month folder {@code folderId}, its day entries and drafts in one transaction, and
     * hands back the deleted rows (folder row and entries, full rows) for an undo with
     * {@link #restore}. Drafts are not restored.
     *
     * @param callback receives the deleted rows (empty if the folder did not exist)
     */
    public void deleteFolderForUndo(@NonNull UUID folderId,
                                    @NonNull ResultCallback<List<DiaryEntry>> callback) {
        submit(() -> mDiaryEntryDao.deleteFolderReturningRows(folderId), callback);
    }

    /**
     * Re-inserts {@code rows} (e.g. from {@link #deleteFolderForUndo}) unchanged, timestamps
     * included, in one transaction. Rows whose id exists again are skipped, never overwritten.
     *
     * @param callback receives the number of rows inserted
     */
    public void restore(@NonNull List<DiaryEntry> rows, @NonNull ResultCallback<Integer> callback) {
        submit(() -> {
            if (rows.isEmpty()) return 0;
            int added = 0;
            for (Long rowId : mDiaryEntryDao.insertAllIgnoringConflicts(rows)) {
                if (rowId != null && rowId != -1L) added++;
            }
            return added;
        }, callback);
    }

    /** Fire-and-forget {@link #deleteAll(ResultCallback)}. */
    public void deleteAll() {
        deleteAll(ResultCallback.ignore());
    }

    /**
     * Deletes every row and every draft in one transaction, then scrubs the files: checkpoints
     * the write-ahead log into the database and truncates it, rebuilds the database with
     * {@code VACUUM} (so no freed page keeps old text; {@code secure_delete} already zeroes them)
     * and truncates the log again, since {@code VACUUM} itself writes through it. Irreversible.
     * The callback's success means the rows are gone; a failure of the scrub is reported as an
     * error after the rows were deleted.
     */
    public void deleteAll(@NonNull ResultCallback<Void> callback) {
        submit(() -> {
            mDiaryEntryDao.deleteEverything();
            scrubDatabaseFiles();
            return null;
        }, callback);
    }

    /** Checkpoint (TRUNCATE), VACUUM, checkpoint (TRUNCATE). Must run outside a transaction. */
    @WorkerThread
    private void scrubDatabaseFiles() {
        androidx.sqlite.db.SupportSQLiteDatabase db = mDb.getOpenHelper().getWritableDatabase();
        checkpoint(db);
        db.execSQL("VACUUM");
        checkpoint(db);
    }

    private static void checkpoint(androidx.sqlite.db.SupportSQLiteDatabase db) {
        // A PRAGMA that returns a row must be run as a query, and the cursor read, to take effect.
        try (android.database.Cursor c = db.query("PRAGMA wal_checkpoint(TRUNCATE)")) {
            c.moveToFirst();
        }
    }

    // --- Counts ----------------------------------------------------------------------------------

    /**
     * Counts every month folder with a plain {@code COUNT(*)}.
     *
     * @param callback receives the number of month folders
     */
    public void countFolders(@NonNull ResultCallback<Integer> callback) {
        submit(() -> mDiaryEntryDao.countFoldersNow(DiaryEntry.FOLDER_GROUP), callback);
    }

    /**
     * Counts every row that is not a month folder with a plain {@code COUNT(*)}: all day entries,
     * including any whose folder is missing (B6), so "Delete all data" names every stored entry.
     *
     * @param callback receives the number of day entries
     */
    public void countEntries(@NonNull ResultCallback<Integer> callback) {
        submit(() -> mDiaryEntryDao.countEntriesNow(DiaryEntry.FOLDER_GROUP), callback);
    }

    /**
     * Counts the day entries dated on one day, in any month folder (the daily writing reminder
     * skips days that already have one).
     *
     * @param month 0-based, like {@link java.util.Calendar#MONTH}
     * @param callback receives the number of entries dated that day
     */
    public void countEntriesOnDay(int year, int month, int day,
                                  @NonNull ResultCallback<Integer> callback) {
        submit(() -> mDiaryEntryDao.countEntriesOnDayNow(year, month, day, DiaryEntry.FOLDER_GROUP),
            callback);
    }

    // --- Drafts --------------------------------------------------------------------------------

    /** Fire-and-forget {@link #saveDraft(EntryDraft, ResultCallback)}. */
    public void saveDraft(@NonNull EntryDraft draft) {
        saveDraft(draft, ResultCallback.ignore());
    }

    /**
     * Saves (inserts or replaces) the draft of its editor target; sets its key from
     * {@code folderId}/{@code entryId} and {@code updatedAt} to now. The object is handed to the
     * executor: pass a fresh one each time, do not change it afterwards.
     */
    public void saveDraft(@NonNull EntryDraft draft, @NonNull ResultCallback<Void> callback) {
        draft.key = EntryDraft.keyFor(draft.folderId, draft.entryId);
        draft.updatedAt = mClock.currentTimeMillis();
        submit(() -> {
            mDiaryEntryDao.upsertDraft(draft);
            return null;
        }, callback);
    }

    /**
     * Reads the draft for editing {@code entryId} (or a new entry if null) in {@code folderId}.
     *
     * @param callback receives the draft, or {@code null} if there is none
     */
    public void getDraft(@NonNull UUID folderId, @Nullable UUID entryId,
                         @NonNull ResultCallback<EntryDraft> callback) {
        String key = EntryDraft.keyFor(folderId, entryId);
        submit(() -> mDiaryEntryDao.getDraftNow(key), callback);
    }

    /** Reads the most recently saved draft of any entry; {@code null} if there is none. */
    public void getLatestDraft(@NonNull ResultCallback<EntryDraft> callback) {
        submit(mDiaryEntryDao::getLatestDraftNow, callback);
    }

    /** Fire-and-forget {@link #clearDraft(UUID, UUID, ResultCallback)}. */
    public void clearDraft(@NonNull UUID folderId, @Nullable UUID entryId) {
        clearDraft(folderId, entryId, ResultCallback.ignore());
    }

    /** Deletes the draft for editing {@code entryId} (or a new entry if null) in {@code folderId}. */
    public void clearDraft(@NonNull UUID folderId, @Nullable UUID entryId,
                           @NonNull ResultCallback<Void> callback) {
        String key = EntryDraft.keyFor(folderId, entryId);
        submit(() -> {
            mDiaryEntryDao.deleteDraft(key);
            return null;
        }, callback);
    }

    // --- Reads ---------------------------------------------------------------------------------

    /** @return LiveData of one row by id (emits {@code null} if missing). */
    public LiveData<DiaryEntry> getEntry(java.util.UUID id) {
        return mDiaryEntryDao.getEntry(id);
    }

    /** @return LiveData of the day entries inside month folder {@code folderId} (unsorted, full rows). */
    public LiveData<List<DiaryEntry>> getEntriesInFolder(UUID folderId) {
        return mDiaryEntryDao.getEntriesInFolder(folderId);
    }

    /**
     * @return LiveData of previews (first 300 characters of the text) of the day entries in
     *     month folder {@code folderId}, oldest first with the same-day tie-break.
     */
    public LiveData<List<EntryPreview>> getEntryPreviewsInFolder(UUID folderId) {
        return mDiaryEntryDao.getEntryPreviewsInFolder(folderId);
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

    /**
     * @param query  text to find in titles and bodies (case-insensitive for ASCII, wildcards
     *               matched literally); null or blank matches every entry
     * @param filter favourites/mood/year filter, or null for {@link SearchFilter#NONE}
     * @return LiveData of matching day-entry previews, newest first
     */
    public LiveData<List<EntryPreview>> search(@Nullable String query, @Nullable SearchFilter filter) {
        SearchFilter f = filter == null ? SearchFilter.NONE : filter;
        return mDiaryEntryDao.search(SearchQuery.containsPattern(query), f.favoritesOnly, f.mood,
                f.year, DiaryEntry.FOLDER_GROUP);
    }

    /**
     * @param month       0-based month
     * @param day         day of month
     * @param currentYear entries from this year and later are left out
     * @return LiveData of previews of entries on the same month/day in earlier years, newest first
     */
    public LiveData<List<EntryPreview>> onThisDay(int month, int day, int currentYear) {
        return mDiaryEntryDao.onThisDay(month, day, currentYear, DiaryEntry.FOLDER_GROUP);
    }

    /**
     * @param month 0-based month
     * @return LiveData of the days (ascending, distinct) of that month that have entries, by
     *     entry date, regardless of folder
     */
    public LiveData<List<Integer>> entryDaysInMonth(int year, int month) {
        return mDiaryEntryDao.entryDaysInMonth(year, month, DiaryEntry.FOLDER_GROUP);
    }

    /** @return LiveData of one {@link EntryStat} per day entry, oldest first (no text loaded). */
    public LiveData<List<EntryStat>> statsRows() {
        return mDiaryEntryDao.statsRows(DiaryEntry.FOLDER_GROUP);
    }

    /**
     * Backup export: on the background executor, reads every row once, in insertion order
     * ({@link DiaryEntryDAO#getAllEntriesNow()}), and hands it to {@code sink}. {@code callback}
     * then receives the number of <b>day entries</b> exported (month folders are not counted,
     * B11), or the exception thrown by the read or the sink, on the main thread.
     */
    public void exportEntries(BackupSink sink, ResultCallback<Integer> callback) {
        mExecutor.execute(() -> {
            try {
                List<DiaryEntry> entries = mDiaryEntryDao.getAllEntriesNow();
                sink.write(entries);
                int dayEntries = 0;
                for (DiaryEntry e : entries) {
                    if (!e.isFolder()) dayEntries++;
                }
                postSuccess(callback, dayEntries);
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    /**
     * Backup import: on the background executor, gets all entries from {@code source} first
     * (so a parse error imports nothing), then, in one transaction, plans the import against the
     * current rows with {@link ImportPlanner} and inserts the result with
     * {@link DiaryEntryDAO#insertAllIgnoringConflicts(List)}. Existing rows are never changed:
     * rows whose id already exists are skipped; incoming months the diary already has are merged
     * into the existing month (B3); entries whose month folder is missing go into a folder for
     * their month, created if needed (B6). {@code callback} receives the counts (day entries and
     * months, see {@link ImportResult}), or the exception from {@code source} or the DB, on the
     * main thread.
     */
    public void importEntries(BackupSource source, ResultCallback<ImportResult> callback) {
        mExecutor.execute(() -> {
            try {
                List<DiaryEntry> entries = source.read();
                long now = mClock.currentTimeMillis();
                ImportResult result = mDb.runInTransaction(() -> {
                    ImportPlanner.Plan plan = ImportPlanner.plan(entries,
                            mDiaryEntryDao.getAllFoldersNow(DiaryEntry.FOLDER_GROUP),
                            new java.util.HashSet<>(mDiaryEntryDao.getAllIdsNow()), now);
                    int added = 0;
                    if (!plan.rows.isEmpty()) {
                        List<Long> rowIds = mDiaryEntryDao.insertAllIgnoringConflicts(plan.rows);
                        for (int i = 0; i < rowIds.size(); i++) {
                            Long rowId = rowIds.get(i);
                            if (rowId != null && rowId != -1L && !plan.rows.get(i).isFolder()) {
                                added++;
                            }
                        }
                    }
                    // The plan only holds new ids, so added == plan.entriesAdded; anything
                    // else was skipped by the database and counts as already present.
                    int skipped = plan.entriesPresent + (plan.entriesAdded - added);
                    return new ImportResult(added, skipped, plan.monthsMerged, plan.monthsCreated);
                });
                postSuccess(callback, result);
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    /** Runs {@code work} on the executor; result or exception goes to {@code callback} on the main thread. */
    private <T> void submit(@NonNull Work<T> work, @NonNull ResultCallback<T> callback) {
        mExecutor.execute(() -> {
            T result;
            try {
                result = work.run();
            } catch (Exception e) {
                postError(callback, e);
                return;
            }
            postSuccess(callback, result);
        });
    }

    private <T> void postSuccess(ResultCallback<T> callback, T result) {
        mMainHandler.post(() -> callback.onSuccess(result));
    }

    private <T> void postError(ResultCallback<T> callback, Exception e) {
        mMainHandler.post(() -> callback.onError(e));
    }
}