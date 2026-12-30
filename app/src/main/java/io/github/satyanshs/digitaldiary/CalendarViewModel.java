package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import java.util.Calendar;
import java.util.List;

/**
 * State of the calendar screen ({@link CalendarFragment}): month or year view, the month shown and
 * a highlighted day (saved state, so they survive rotation and process death), and the entries
 * they need.
 */
public class CalendarViewModel extends ViewModel {
  // Keys must differ from the nav arguments "year"/"month", which the SavedStateHandle also holds.
  private static final String KEY_YEAR = "calendar_shown_year";
  private static final String KEY_MONTH = "calendar_shown_month";
  private static final String KEY_YEAR_VIEW = "calendar_year_view";
  private static final String KEY_HIGHLIGHT = "calendar_highlighted_day";

  /** What the screen shows. */
  public static final class Page {
    public final int year;
    /** 0-based; the year view keeps it for going back to the month view. */
    public final int month;
    public final boolean yearView;
    /** Day of the month that was tapped in the year view, or 0. */
    public final int highlight;

    Page(int year, int month, boolean yearView, int highlight) {
      this.year = year;
      this.month = month;
      this.yearView = yearView;
      this.highlight = highlight;
    }
  }

  /** The entries of the month {@code year}/{@code month}. */
  public static final class MonthEntries {
    public final int year;
    public final int month;
    @NonNull public final List<EntryPreview> entries;

    MonthEntries(int year, int month, @NonNull List<EntryPreview> entries) {
      this.year = year;
      this.month = month;
      this.entries = entries;
    }
  }

  /** The moods of the year {@code year}. */
  public static final class YearEntries {
    public final int year;
    @NonNull public final YearMoods moods;

    YearEntries(int year, @NonNull YearMoods moods) {
      this.year = year;
      this.moods = moods;
    }
  }

  private final SavedStateHandle mState;
  private final MutableLiveData<Page> mPage = new MutableLiveData<>();
  private final LiveData<MonthEntries> mMonthEntries;
  private final LiveData<YearEntries> mYearEntries;

  public CalendarViewModel(@NonNull SavedStateHandle state) {
    mState = state;
    DiaryRepository repository = DiaryRepository.getInstance();
    mMonthEntries = Transformations.switchMap(mPage, page -> page.yearView ? null
        : Transformations.map(repository.getEntryPreviewsInMonth(page.year, page.month),
            entries -> new MonthEntries(page.year, page.month, entries)));
    mYearEntries = Transformations.switchMap(mPage, page -> !page.yearView ? null
        : Transformations.map(repository.getEntryMoodsInYear(page.year),
            entries -> new YearEntries(page.year, YearMoods.ofYear(page.year, entries))));
  }

  /**
   * Chooses the month shown the first time (nav arguments; -1 = the current month). Later calls
   * (after rotation) keep the saved page.
   */
  void init(int year, int month) {
    if (mPage.getValue() != null) return;
    Integer savedYear = mState.get(KEY_YEAR);
    Integer savedMonth = mState.get(KEY_MONTH);
    if (savedYear != null && savedMonth != null && savedYear >= 1 && savedMonth >= 0 && savedMonth <= 11) {
      Integer highlight = mState.get(KEY_HIGHLIGHT);
      mPage.setValue(new Page(savedYear, savedMonth, Boolean.TRUE.equals(mState.get(KEY_YEAR_VIEW)),
          highlight == null ? 0 : highlight));
      return;
    }
    Calendar today = Calendar.getInstance();
    boolean valid = year >= 1 && year <= 9999 && month >= 0 && month <= 11;
    show(valid ? year : today.get(Calendar.YEAR), valid ? month : today.get(Calendar.MONTH), false, 0);
  }

  /** Shows {@code month} (0-based, can be outside 0-11) of {@code year}, clamped to 1-9999. */
  private void show(int year, int month, boolean yearView, int highlight) {
    int months = Math.max(12, Math.min(9999 * 12 + 11, year * 12 + month));
    Page page = new Page(months / 12, months % 12, yearView, highlight);
    mState.set(KEY_YEAR, page.year);
    mState.set(KEY_MONTH, page.month);
    mState.set(KEY_YEAR_VIEW, page.yearView);
    mState.set(KEY_HIGHLIGHT, page.highlight);
    mPage.setValue(page);
  }

  /** Another month (or year) in the view that is open. */
  void show(int year, int month) {
    show(year, month, page().yearView, 0);
  }

  /** The month view with a day highlighted; 0 = none. */
  void showDay(int month, int day) {
    show(page().year, month, false, day);
  }

  void setYearView(boolean yearView) {
    Page page = page();
    if (page.yearView != yearView) show(page.year, page.month, yearView, 0);
  }

  /** Moves by {@code delta} months, or years in the year view. */
  void step(int delta) {
    Page page = page();
    if (!page.yearView) {
      show(page.year, page.month + delta);
    } else if (page.year + delta >= 1 && page.year + delta <= 9999) {
      show(page.year + delta, page.month);
    }
  }

  @NonNull
  private Page page() {
    Page page = mPage.getValue();
    if (page == null) throw new IllegalStateException("init() first");
    return page;
  }

  @NonNull
  public LiveData<Page> getPage() {
    return mPage;
  }

  /** Entries dated in the month shown, oldest first; nothing in the year view. */
  @NonNull
  public LiveData<MonthEntries> getMonthEntries() {
    return mMonthEntries;
  }

  /** Moods of the year shown; nothing in the month view. */
  @NonNull
  public LiveData<YearEntries> getYearEntries() {
    return mYearEntries;
  }
}
