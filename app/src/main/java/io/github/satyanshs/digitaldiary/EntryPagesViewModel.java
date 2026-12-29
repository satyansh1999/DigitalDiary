package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * State of the reading screen ({@link DayViewFragment}): which entries can be swiped through and
 * which one is shown. The entry shown and, when opened from Search, the entries found are in the
 * saved state, so they survive rotation and process death.
 *
 * <p>Only ids are read for the whole diary. Whole entries are loaded one by one for the page shown
 * and its neighbours; the pages and the bar below them share these.
 */
public class EntryPagesViewModel extends ViewModel {
  // Keys must differ from the screen's nav arguments, which the SavedStateHandle also holds.
  private static final String KEY_CURRENT = "pages_current";
  private static final String KEY_FOUND = "pages_found";

  private final SavedStateHandle mState;
  private final DiaryRepository mRepository = DiaryRepository.getInstance();
  private final MutableLiveData<EntryPages> mPages = new MutableLiveData<>();
  private final Map<UUID, LiveData<DiaryEntry>> mEntries = new HashMap<>();
  private final LiveData<DiaryEntry> mPrevious = neighbour(-1);
  private final LiveData<DiaryEntry> mShown = neighbour(0);
  private final LiveData<DiaryEntry> mNext = neighbour(1);

  public EntryPagesViewModel(@NonNull SavedStateHandle state) {
    mState = state;
  }

  /** Whether {@link #init} still has to be called. */
  boolean isNew() {
    return mState.get(KEY_CURRENT) == null;
  }

  /** @param found the entries to swipe through, or null for the whole diary */
  void init(@NonNull UUID entryId, @Nullable List<UUID> found) {
    mState.set(KEY_CURRENT, entryId);
    if (found != null) mState.set(KEY_FOUND, EntryPages.pack(found));
  }

  /** Reads the order of the diary again: dates may have changed or entries may be gone. */
  void refresh() {
    mRepository.loadEntryIds(new DiaryRepository.ResultCallback<List<UUID>>() {
      @Override
      public void onSuccess(@NonNull List<UUID> diary) {
        EntryPages before = mPages.getValue();
        setPages(EntryPages.of(diary, EntryPages.unpack(mState.get(KEY_FOUND)), currentId(), before));
      }

      @Override
      public void onError(@NonNull Exception e) {
        if (mPages.getValue() == null) setPages(EntryPages.only(currentId()));
      }
    });
  }

  /** The page at {@code index} is shown now. */
  void show(int index) {
    EntryPages pages = mPages.getValue();
    if (pages != null && index >= 0 && index < pages.ids.size()) setPages(pages.at(index));
  }

  private void setPages(@NonNull EntryPages pages) {
    if (pages.isSameAs(mPages.getValue())) return;
    if (!pages.isEmpty()) mState.set(KEY_CURRENT, pages.id(0));
    mPages.setValue(pages);
    // Forget entries that are no longer near.
    for (UUID id : new ArrayList<>(mEntries.keySet())) {
      if (!id.equals(pages.id(-1)) && !id.equals(pages.id(0)) && !id.equals(pages.id(1))) {
        mEntries.remove(id);
      }
    }
  }

  @NonNull
  private UUID currentId() {
    UUID id = mState.get(KEY_CURRENT);
    if (id == null) throw new IllegalStateException("init() was not called");
    return id;
  }

  /** Empty pages mean that there is nothing left to read. */
  @NonNull
  LiveData<EntryPages> getPages() {
    return mPages;
  }

  /** The entry shown; null until loaded. Can briefly be the one shown before. */
  @NonNull
  LiveData<DiaryEntry> getShown() {
    return mShown;
  }

  /** The earlier neighbour of the entry shown; null if there is none. */
  @NonNull
  LiveData<DiaryEntry> getPrevious() {
    return mPrevious;
  }

  /** The later neighbour of the entry shown; null if there is none. */
  @NonNull
  LiveData<DiaryEntry> getNext() {
    return mNext;
  }

  /** The whole entry, kept up to date. */
  @NonNull
  LiveData<DiaryEntry> getEntry(@NonNull UUID id) {
    LiveData<DiaryEntry> entry = mEntries.get(id);
    if (entry == null) mEntries.put(id, entry = mRepository.getEntry(id));
    return entry;
  }

  @NonNull
  private LiveData<DiaryEntry> neighbour(int steps) {
    return Transformations.switchMap(mPages, pages -> {
      UUID id = pages.id(steps);
      return id == null ? new MutableLiveData<>(null) : getEntry(id);
    });
  }
}
