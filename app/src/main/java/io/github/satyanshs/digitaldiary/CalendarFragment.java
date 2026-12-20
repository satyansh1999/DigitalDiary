package io.github.satyanshs.digitaldiary;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Calendar screen (nav destination {@code calendarFragment}, from the home toolbar): one month as
 * a grid of days.
 *
 * <p>Header: ‹ and › change the month; a tap on the title ("December 2026") opens
 * {@link MonthYearPickerDialog}. Columns start on the locale's first day of the week
 * ({@link Calendar#getFirstDayOfWeek()}) with localised weekday names; the cells come from
 * {@link CalendarGrid}. Days with entries have a tinted circle and a dot; today is a filled
 * circle. Every cell reads e.g. "Today, Tuesday 3 March, 2 entries" to screen readers. Below
 * the grid: "5 entries on 4 days" and a "Today" button when another month is shown.
 *
 * <p>Tapping a day: one entry opens it ({@code viewEntryAction}); several, or none, open
 * {@link CalendarDaySheet}, which lists them and offers to write an entry for that day (creating
 * the month first if the diary doesn't have it).
 *
 * <p>Nav arguments {@code year}/{@code month} (-1 = current month) choose the first month; then
 * the month lives in {@link CalendarViewModel}'s saved state (rotation, process death).
 */
public class CalendarFragment extends Fragment {
  static final String REQUEST_PICK_MONTH = "calendar_pick_month";

  private CalendarViewModel mCalendar;
  private MaterialButton mTitle;
  private View mTodayButton;
  private TextView mSummary;
  private LinearLayout mGrid;
  private CalendarViewModel.YearMonth mShown;
  private List<EntryPreview> mEntries = Collections.emptyList();

  public CalendarFragment() {
    super(R.layout.fragment_calendar);
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mCalendar = new ViewModelProvider(this).get(CalendarViewModel.class);
    CalendarFragmentArgs args = CalendarFragmentArgs.fromBundle(requireArguments());
    mCalendar.init(args.getYear(), args.getMonth());
    getChildFragmentManager().setFragmentResultListener(REQUEST_PICK_MONTH, this, (key, result) ->
        mCalendar.show(MonthYearPickerDialog.year(result), MonthYearPickerDialog.month(result)));
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mTitle = view.findViewById(R.id.button_calendar_title);
    mTodayButton = view.findViewById(R.id.button_calendar_today);
    mSummary = view.findViewById(R.id.text_calendar_summary);
    mGrid = view.findViewById(R.id.grid_calendar);
    view.findViewById(R.id.button_calendar_previous).setOnClickListener(v -> mCalendar.step(-1));
    view.findViewById(R.id.button_calendar_next).setOnClickListener(v -> mCalendar.step(+1));
    mTitle.setOnClickListener(v -> {
      if (mShown != null) {
        MonthYearPickerDialog.newInstance(mShown.year, mShown.month)
            .showOnce(getChildFragmentManager());
      }
    });
    mTodayButton.setOnClickListener(v -> {
      Calendar today = Calendar.getInstance();
      mCalendar.show(today.get(Calendar.YEAR), today.get(Calendar.MONTH));
    });
    addWeekdayHeaders(view.findViewById(R.id.row_calendar_weekdays));

    mCalendar.getShown().observe(getViewLifecycleOwner(), shown -> {
      // Old entries must not be drawn into the new month while its query runs.
      if (mShown != null && (mShown.year != shown.year || mShown.month != shown.month)) {
        mEntries = Collections.emptyList();
      }
      mShown = shown;
      render();
    });
    mCalendar.getMonthEntries().observe(getViewLifecycleOwner(), entries -> {
      mEntries = entries;
      render();
    });
  }

  /** The seven weekday names, in the locale's order. */
  private void addWeekdayHeaders(@NonNull LinearLayout row) {
    Locale locale = Locale.getDefault();
    int firstDay = Calendar.getInstance().getFirstDayOfWeek();
    for (int weekday : CalendarGrid.weekdayOrder(firstDay)) {
      TextView label = new TextView(row.getContext());
      label.setText(DateLabels.shortWeekdayName(weekday, locale));
      label.setGravity(android.view.Gravity.CENTER);
      label.setMaxLines(1);
      TextViewCompat.setTextAppearance(label, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
      label.setTextColor(MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurfaceVariant));
      row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }
  }

  /** Redraws the title, the grid and the summary for {@link #mShown} and {@link #mEntries}. */
  private void render() {
    if (mShown == null || getView() == null) return;
    Locale locale = Locale.getDefault();
    int year = mShown.year, month = mShown.month;
    String monthTitle = DateLabels.monthYear(month, year, locale);
    mTitle.setText(monthTitle);
    mTitle.setContentDescription(getString(R.string.calendar_title_description, monthTitle));

    Calendar today = Calendar.getInstance();
    boolean thisMonth = today.get(Calendar.YEAR) == year && today.get(Calendar.MONTH) == month;
    int todayDay = thisMonth ? today.get(Calendar.DAY_OF_MONTH) : 0;
    mTodayButton.setVisibility(thisMonth ? View.INVISIBLE : View.VISIBLE);

    int[] counts = countsByDay(mEntries);
    CalendarGrid grid = CalendarGrid.of(year, month, today.getFirstDayOfWeek());
    mGrid.removeAllViews();
    LayoutInflater inflater = LayoutInflater.from(mGrid.getContext());
    for (int r = 0; r < grid.rows; r++) {
      LinearLayout row = new LinearLayout(mGrid.getContext());
      row.setOrientation(LinearLayout.HORIZONTAL);
      for (int c = 0; c < CalendarGrid.COLUMNS; c++) {
        View cell = inflater.inflate(R.layout.item_calendar_day, row, false);
        bindCell(cell, year, month, grid.dayAt(r * CalendarGrid.COLUMNS + c), todayDay, counts, locale);
        row.addView(cell);
      }
      mGrid.addView(row);
    }

    int entries = 0, days = 0;
    for (int count : counts) {
      entries += count;
      if (count > 0) days++;
    }
    mSummary.setText(entries == 0
        ? getString(R.string.calendar_month_none, monthTitle)
        : getResources().getQuantityString(R.plurals.calendar_month_summary, entries, days, entries));
  }

  private void bindCell(@NonNull View cell, int year, int month, int day, int todayDay,
                        @NonNull int[] counts, @NonNull Locale locale) {
    TextView number = cell.findViewById(R.id.text_calendar_day);
    View dot = cell.findViewById(R.id.dot_calendar_day);
    if (day == 0) {
      number.setText(null);
      ((FrameLayout) cell).setForeground(null);
      cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      return;
    }
    int count = counts[day];
    boolean isToday = day == todayDay;
    number.setText(String.format(locale, "%d", day));
    if (isToday) {
      number.setBackgroundResource(R.drawable.bg_calendar_today);
      number.setTextColor(MaterialColors.getColor(number, com.google.android.material.R.attr.colorOnPrimary));
    } else if (count > 0) {
      number.setBackgroundResource(R.drawable.bg_calendar_entry_day);
      number.setTextColor(MaterialColors.getColor(number, com.google.android.material.R.attr.colorOnPrimaryContainer));
    } else {
      number.setBackground(null);
      number.setTextColor(MaterialColors.getColor(number, com.google.android.material.R.attr.colorOnSurface));
    }
    number.setTypeface(null, count > 0 || isToday ? Typeface.BOLD : Typeface.NORMAL);
    dot.setVisibility(count > 0 ? View.VISIBLE : View.INVISIBLE);

    String label = DateLabels.weekdayDayMonth(year, month, day, locale);
    if (isToday) label = getString(R.string.calendar_day_today, label);
    if (count > 0) label = getResources().getQuantityString(R.plurals.calendar_day_entries, count, label, count);
    cell.setContentDescription(label);
    cell.setOnClickListener(v -> onDayClicked(year, month, day));
  }

  /** One entry: open it. Otherwise the day sheet (list, or "write an entry"). */
  private void onDayClicked(int year, int month, int day) {
    List<EntryPreview> onDay = entriesOn(mEntries, day);
    if (onDay.size() == 1) {
      UUID id = onDay.get(0).id;
      NavHelper.navigate(this, CalendarFragmentDirections.viewEntryAction(id));
    } else {
      CalendarDaySheet.newInstance(year, month, day).showOnce(getChildFragmentManager());
    }
  }

  /** @return entries per day of month, index 1-31 (index 0 unused). */
  @NonNull
  static int[] countsByDay(@NonNull List<EntryPreview> entries) {
    int[] counts = new int[32];
    for (EntryPreview entry : entries) {
      if (entry.day >= 1 && entry.day <= 31) counts[entry.day]++;
    }
    return counts;
  }

  /** @return the entries of {@code day}, oldest first. */
  @NonNull
  static List<EntryPreview> entriesOn(@NonNull List<EntryPreview> entries, int day) {
    List<EntryPreview> result = new ArrayList<>();
    for (EntryPreview entry : entries) {
      if (entry.day == day) result.add(entry);
    }
    Collections.sort(result, EntryDateComparator.PREVIEWS);
    return result;
  }
}
