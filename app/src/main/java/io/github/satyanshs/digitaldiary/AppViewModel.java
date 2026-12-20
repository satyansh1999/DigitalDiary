package io.github.satyanshs.digitaldiary;

import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import java.util.List;
import java.util.UUID;

/**
 * The app's only ViewModel: a thin pass-through from the UI to {@link DiaryRepository}.
 *
 * <p>Layer: {@link DiaryRepository} &rarr; <b>ViewModel</b> &rarr; {@link MonthFragment},
 * {@link MonthPickerSheet}, {@link DayFragment}, {@link DayViewFragment},
 * {@link DayEditFragment}, {@link SettingsFragment}.
 *
 * <p>Every screen uses its own fragment-scoped instance ({@code new ViewModelProvider(this)})
 * and reads rows by id with {@link #getEntry(UUID)}. The older "selected entry" holder
 * ({@link #loadEntry(UUID)} / {@link #getEntryLiveData()}) is kept for compatibility but no
 * screen uses it any more.
 *
 * <p>Write methods return immediately; the work runs on the repository's background executor.
 */
public class AppViewModel extends ViewModel {
    private static final String TAG = "AppViewModel";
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

    /** Async insert (background thread). */
    public void insert(DiaryEntry entry) {
        mRepository.insert(entry);
    }
    /** Async update (background thread). */
    public void update(DiaryEntry entry) {
        mRepository.update(entry);
    }
    /** Async delete of a single row (background thread). */
    public void delete(DiaryEntry entry) {
        mRepository.delete(entry);
    }

    /** @return LiveData of all month folders, unsorted. */
    public LiveData<List<DiaryEntry>> getAllFolders() {
        return mRepository.getAllFolders();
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
    /** @return LiveData of the day entries in month folder {@code folderId}, unsorted. */
    public LiveData<List<DiaryEntry>> getEntriesInFolder(UUID folderId) {
        return mRepository.getEntriesInFolder(folderId);
    }
    /** @return LiveData of every row in the table. */
    public LiveData<List<DiaryEntry>> getAllEntries() {
        return mRepository.getAllEntries();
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

    /** Async delete of month folder {@code folderId} and all its day entries. */
    public void deleteFolder(UUID folderId) {
        mRepository.deleteFolder(folderId);
    }
    /** Async delete of the entire table. Irreversible. */
    void deleteAll() {
        Log.d(TAG, "Deleting all data");
        mRepository.deleteAll();
    }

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
