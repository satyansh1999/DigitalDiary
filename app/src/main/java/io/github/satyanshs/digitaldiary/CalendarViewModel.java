package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * State of the calendar screen ({@link CalendarFragment}) and its day sheet
 * ({@link CalendarDaySheet}): the month shown (saved state, so it survives rotation and process
 * death), the entries dated in that month, and the diary's month folders (to know whether a day
 * can get a new entry without creating its month first).
 */
public class CalendarViewModel extends ViewModel {
  // Keys must differ from the nav arguments "year"/"month", which the SavedStateHandle also holds.
  private static final String KEY_YEAR = "calendar_shown_year";
  private static final String KEY_MONTH = "calendar_shown_month";

  /** A year and 0-based month. */
  public static final class YearMonth {
    public final int year;
    public final int month;

    YearMonth(int year, int month) {
      this.year = year;
      this.month = month;
    }
  }

  private final SavedStateHandle mState;
  private final DiaryRepository mRepository;
  private final MutableLiveData<YearMonth> mShown = new MutableLiveData<>();
  private final LiveData<List<EntryPreview>> mMonthEntries;

  public CalendarViewModel(@NonNull SavedStateHandle state) {
    mState = state;
    mRepository = DiaryRepository.getInstance();
    mMonthEntries = Transformations.switchMap(mShown, ym ->
        Transformations.map(mRepository.search(null, SearchFilter.NONE.withYear(ym.year)),
            rows -> inMonth(rows, ym.month)));
  }

  /**
   * Chooses the month shown the first time (nav arguments; -1 = the current month). Later calls
   * (after rotation) keep the saved month.
   */
  void init(int year, int month) {
    Integer savedYear = mState.get(KEY_YEAR);
    Integer savedMonth = mState.get(KEY_MONTH);
    if (savedYear != null && savedMonth != null && savedYear >= 1 && savedMonth >= 0 && savedMonth <= 11) {
      if (mShown.getValue() == null) mShown.setValue(new YearMonth(savedYear, savedMonth));
      return;
    }
    Calendar today = Calendar.getInstance();
    boolean valid = year >= 1 && year <= 9999 && month >= 0 && month <= 11;
    show(valid ? year : today.get(Calendar.YEAR), valid ? month : today.get(Calendar.MONTH));
  }

  /** Shows {@code month} (0-based) of {@code year}, clamped to 1-9999. */
  void show(int year, int month) {
    if (year < 1 || (year == 1 && month < 0)) {
      year = 1;
      month = Math.max(0, month);
    }
    while (month < 0) {
      month += 12;
      year--;
    }
    while (month > 11) {
      month -= 12;
      year++;
    }
    if (year > 9999) {
      year = 9999;
      month = 11;
    }
    mState.set(KEY_YEAR, year);
    mState.set(KEY_MONTH, month);
    mShown.setValue(new YearMonth(year, month));
  }

  /** Moves by {@code delta} months. */
  void step(int delta) {
    YearMonth ym = mShown.getValue();
    if (ym != null) show(ym.year, ym.month + delta);
  }

  @NonNull
  public LiveData<YearMonth> getShown() {
    return mShown;
  }

  /** Entries dated in the month shown, newest first. */
  @NonNull
  public LiveData<List<EntryPreview>> getMonthEntries() {
    return mMonthEntries;
  }

  /** All month folders. */
  @NonNull
  public LiveData<List<DiaryEntry>> getFolders() {
    return mRepository.getAllFolders();
  }

  @NonNull
  static List<EntryPreview> inMonth(@Nullable List<EntryPreview> rows, int month) {
    if (rows == null) return Collections.emptyList();
    List<EntryPreview> result = new ArrayList<>();
    for (EntryPreview row : rows) {
      if (row.month == month) result.add(row);
    }
    return result;
  }

  /** @return the folder of {@code month}/{@code year}, or null. */
  @Nullable
  static DiaryEntry findFolder(@Nullable List<DiaryEntry> folders, int year, int month) {
    if (folders == null) return null;
    for (DiaryEntry folder : folders) {
      if (folder.getYear() == year && folder.getMonth() == month) return folder;
    }
    return null;
  }
}
