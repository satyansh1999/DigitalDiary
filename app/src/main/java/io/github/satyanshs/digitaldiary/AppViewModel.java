package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import java.util.List;
import java.util.UUID;

/**
 * The app's main ViewModel: a thin pass-through from the UI to {@link DiaryRepository}. See the
 * repository for the details of every method (threading, timestamps, drafts).
 *
 * <p>Layer: {@link DiaryRepository} &rarr; <b>ViewModel</b> &rarr; {@link MonthFragment},
 * {@link MonthPickerSheet}, {@link DayFragment}, {@link DayViewFragment},
 * {@link DayEditFragment}, {@link SettingsFragment} and the v5 screens.
 *
 * <p>Every screen uses its own fragment-scoped instance ({@code new ViewModelProvider(this)})
 * and reads rows by id with {@link #getEntry(UUID)}. The older "selected entry" holder
 * ({@link #loadEntry(UUID)} / {@link #getEntryLiveData()}) is kept for compatibility but no
 * screen uses it any more.
 *
 * <p>Write methods return immediately; the work runs on the repository's background executor.
 * The overloads with a {@link DiaryRepository.ResultCallback} report the result or the error on
 * the main thread; the others are fire-and-forget (errors are caught and logged, never thrown).
 * Callbacks are not cancelled when the ViewModel is cleared, so check that the fragment is still
 * added (e.g. {@code isAdded()}) before touching views in them.
 */
public class AppViewModel extends ViewModel {
    private final DiaryRepository mRepository;
    /** Id of the entry selected via {@link #loadEntry(UUID)}; drives {@link #getEntryLiveData()}. */
    private final MutableLiveData<UUID> entryIdLiveData = new MutableLiveData<>();

    /**
     * Used by the default {@code ViewModelProvider} factory (needs a public no-arg constructor).
     * Requires {@link DiaryRepository#init} to have run (done in {@link DiaryApplication}).
     */
    public AppViewModel() {
        mRepository = DiaryRepository.getInstance();
    }

    // --- Writes ----------------------------------------------------------------------------------

    /** Async insert, fire-and-forget. */
    public void insert(DiaryEntry entry) {
        mRepository.insert(entry);
    }
    /** Async insert; {@code callback} gets the inserted entry. See {@link DiaryRepository#insert(DiaryEntry, DiaryRepository.ResultCallback)}. */
    public void insert(@NonNull DiaryEntry entry,
                       @NonNull DiaryRepository.ResultCallback<DiaryEntry> callback) {
        mRepository.insert(entry, callback);
    }
    /** Async update, fire-and-forget. */
    public void update(DiaryEntry entry) {
        mRepository.update(entry);
    }
    /** Async update; {@code callback} gets false if the row no longer exists. */
    public void update(@NonNull DiaryEntry entry,
                       @NonNull DiaryRepository.ResultCallback<Boolean> callback) {
        mRepository.update(entry, callback);
    }
    /** See {@link DiaryRepository#saveNewEntry}. */
    public void saveNewEntry(@NonNull DiaryEntry entry, @NonNull String draftKey,
                             @NonNull DiaryRepository.ResultCallback<DiaryEntry> callback) {
        mRepository.saveNewEntry(entry, draftKey, callback);
    }

    /** See {@link DiaryRepository#saveChangedEntry}. */
    public void saveChangedEntry(@NonNull DiaryEntry entry,
                                 @NonNull DiaryRepository.ResultCallback<Boolean> callback) {
        mRepository.saveChangedEntry(entry, callback);
    }

    /** Moves an entry to the trash, fire-and-forget. */
    public void delete(DiaryEntry entry) {
        mRepository.delete(entry);
    }
    /** Moves an entry to the trash; {@code callback} gets true if it existed. */
    public void delete(@NonNull DiaryEntry entry,
                       @NonNull DiaryRepository.ResultCallback<Boolean> callback) {
        mRepository.delete(entry, callback);
    }
    /** Stars/un-stars an entry; {@code callback} gets true if it exists. */
    public void setFavorite(@NonNull UUID entryId, boolean favorite,
                            @NonNull DiaryRepository.ResultCallback<Boolean> callback) {
        mRepository.setFavorite(entryId, favorite, callback);
    }

    /** Async delete of month folder {@code folderId}, its day entries and drafts, fire-and-forget. */
    public void deleteFolder(UUID folderId) {
        mRepository.deleteFolder(folderId);
    }
    /** As {@link #deleteFolder(UUID)}; {@code callback} gets the number of rows deleted. */
    public void deleteFolder(@NonNull UUID folderId,
                             @NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.deleteFolder(folderId, callback);
    }
    /**
     * Deletes a month with its entries (and drafts) and hands the deleted rows to
     * {@code callback}, for an undo with {@link #restore}.
     */
    public void deleteFolderForUndo(@NonNull UUID folderId,
                                    @NonNull DiaryRepository.ResultCallback<List<DiaryEntry>> callback) {
        mRepository.deleteFolderForUndo(folderId, callback);
    }
    /** Re-inserts rows from {@link #deleteFolderForUndo} in one transaction; {@code callback} gets the count. */
    public void restore(@NonNull List<DiaryEntry> rows,
                        @NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.restore(rows, callback);
    }
    /** Async delete of the entire table and all drafts, fire-and-forget. Irreversible. */
    void deleteAll() {
        mRepository.deleteAll();
    }
    /** Async delete of the entire table and all drafts. Irreversible. */
    void deleteAll(@NonNull DiaryRepository.ResultCallback<Void> callback) {
        mRepository.deleteAll(callback);
    }

    /** Counts month folders ({@code COUNT(*)}); {@code callback} gets the number. */
    public void countFolders(@NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.countFolders(callback);
    }
    /**
     * Counts every stored day entry ({@code COUNT(*)} of all rows that are not month folders,
     * including entries whose month folder is missing); {@code callback} gets the number.
     */
    public void countEntries(@NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.countEntries(callback);
    }

    // --- Drafts ----------------------------------------------------------------------------------

    /** Saves the editor's draft (replaces the previous one of the same entry/new entry). */
    public void saveDraft(@NonNull EntryDraft draft) {
        mRepository.saveDraft(draft);
    }
    /** See {@link DiaryRepository#getDraft}. */
    public void getDraft(@Nullable UUID entryId, @Nullable String key,
                         @NonNull DiaryRepository.ResultCallback<EntryDraft> callback) {
        mRepository.getDraft(entryId, key, callback);
    }

    /** See {@link DiaryRepository#getOpenDrafts}. */
    public void getOpenDrafts(@NonNull DiaryRepository.ResultCallback<List<EntryDraft>> callback) {
        mRepository.getOpenDrafts(callback);
    }

    /** See {@link DiaryRepository#findWriteTarget}. */
    public void findWriteTarget(int date, @NonNull DiaryRepository.ResultCallback<WriteTarget> callback) {
        mRepository.findWriteTarget(date, callback);
    }

    /** See {@link DiaryRepository#clearDraft}. */
    public void clearDraft(@Nullable UUID entryId, @Nullable String key) {
        mRepository.clearDraft(entryId, key);
    }

    // --- Tags and trash --------------------------------------------------------------------------

    /** See {@link DiaryRepository#loadTags}. */
    public void loadTags(@NonNull DiaryRepository.ResultCallback<List<TagUse>> callback) {
        mRepository.loadTags(callback);
    }

    /** See {@link DiaryRepository#getTrash}. */
    public LiveData<List<TrashPreview>> getTrash() {
        return mRepository.getTrash();
    }

    /** See {@link DiaryRepository#countTrash}. */
    public void countTrash(@NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.countTrash(callback);
    }

    /** See {@link DiaryRepository#restoreFromTrash}. */
    public void restoreFromTrash(@NonNull List<UUID> ids,
                                 @NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.restoreFromTrash(ids, callback);
    }

    /** See {@link DiaryRepository#deleteFromTrash}. */
    public void deleteFromTrash(@NonNull List<UUID> ids,
                                @NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.deleteFromTrash(ids, callback);
    }

    /** See {@link DiaryRepository#emptyTrash}. */
    public void emptyTrash(@NonNull DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.emptyTrash(callback);
    }

    // --- Reads -----------------------------------------------------------------------------------

    /** @return LiveData of all month folders, unsorted. */
    public LiveData<List<DiaryEntry>> getAllFolders() {
        return mRepository.getAllFolders();
    }

    /** See {@link DiaryRepository#getEntryPreviewsInMonth}. */
    public LiveData<List<EntryPreview>> getEntryPreviewsInMonth(int year, int month) {
        return mRepository.getEntryPreviewsInMonth(year, month);
    }

    /** See {@link DiaryRepository#getRows}. */
    public LiveData<List<EntryRow>> getRows() {
        return mRepository.getRows();
    }

   /**
     * @return LiveData of all month folders with their entry counts, newest first (home list,
     *         Settings).
     */
    public LiveData<List<FolderSummary>> getFolderSummaries() {
        return mRepository.getFolderSummaries();
    }
    /**
     * @return LiveData of the row (day entry or month folder) with this id; emits {@code null}
     *         if it does not exist or is deleted. Each call returns a new LiveData, so call it
     *         once (e.g. in {@code onCreate}) and keep the result.
     */
    public LiveData<DiaryEntry> getEntry(UUID id) {
        return mRepository.getEntry(id);
    }
    /** @return LiveData of the day entries in month folder {@code folderId}, unsorted, full rows. */
    public LiveData<List<DiaryEntry>> getEntriesInFolder(UUID folderId) {
        return mRepository.getEntriesInFolder(folderId);
    }
    /** @return LiveData of entry previews in month folder {@code folderId}, oldest first. */
    public LiveData<List<EntryPreview>> getEntryPreviewsInFolder(UUID folderId) {
        return mRepository.getEntryPreviewsInFolder(folderId);
    }
    /** @return LiveData of every row in the table. */
    public LiveData<List<DiaryEntry>> getAllEntries() {
        return mRepository.getAllEntries();
    }
    /** @return LiveData of entries on {@code month} (0-based)/{@code day} in years before {@code currentYear}. */
    public LiveData<List<EntryPreview>> onThisDay(int month, int day, int currentYear) {
        return mRepository.onThisDay(month, day, currentYear);
    }
    /** @return LiveData of the days of {@code month} (0-based) of {@code year} that have entries. */
    public LiveData<List<Integer>> entryDaysInMonth(int year, int month) {
        return mRepository.entryDaysInMonth(year, month);
    }
    /** @return LiveData of one stats row per day entry. */
    public LiveData<List<EntryStat>> statsRows() {
        return mRepository.statsRows();
    }

    /**
     * Selects the entry (or month folder) whose id is {@code entryId}; observers of
     * {@link #getEntryLiveData()} then receive that row. Must be called on the main thread
     * ({@code setValue}).
     */
    public void loadEntry(UUID entryId) {
        entryIdLiveData.setValue(entryId);
    }
    /**
     * @return LiveData that follows the id set by {@link #loadEntry(UUID)} and emits the
     *         matching row from the DB (or {@code null}).
     */
    // NOTE: each call builds a new switchMap LiveData, so every caller gets its own derived
    //  stream (they still share entryIdLiveData). Call it once per observer.
    public LiveData<DiaryEntry> getEntryLiveData() {
        return Transformations.switchMap(entryIdLiveData, mRepository::getEntry);
    }

    // --- Backup ----------------------------------------------------------------------------------

    /**
     * Async backup export; see {@link DiaryRepository#exportEntries}. {@code sink} runs on a
     * background thread, {@code callback} (row count) on the main thread.
     */
    public void exportEntries(DiaryRepository.BackupSink sink,
                              DiaryRepository.ResultCallback<Integer> callback) {
        mRepository.exportEntries(sink, callback);
    }

    /**
     * Async backup import that keeps existing rows; see {@link DiaryRepository#importEntries}.
     * {@code source} runs on a background thread, {@code callback} on the main thread.
     */
    public void importEntries(DiaryRepository.BackupSource source,
                              DiaryRepository.ResultCallback<DiaryRepository.ImportResult> callback) {
        mRepository.importEntries(source, callback);
    }
}
