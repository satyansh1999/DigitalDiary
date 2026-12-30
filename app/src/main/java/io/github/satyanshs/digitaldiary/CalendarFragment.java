package io.github.satyanshs.digitaldiary;

import android.content.res.Resources;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Calendar screen (nav destination {@code calendarFragment}) with two views, chosen at the top.
 *
 * <p><b>Month:</b> a grid of days ({@link CalendarGrid}, the week starts as the locale says). A day
 * is on a circle in the colour of its mood, or in an empty one if its entries have none; today has
 * a ring. The summary and the legend below say the colours in words. A tap opens the
 * only entry of the day, or {@link CalendarDaySheet} if there are none or several; a long press
 * always opens the sheet.
 *
 * <p><b>Year:</b> {@link YearMoodsView}; a tap opens the month with the day highlighted.
 *
 * <p>‹ ›, or a swipe, change the month or year, and the title opens {@link MonthYearPickerDialog}.
 * The state is in {@link CalendarViewModel}; nav arguments {@code year}/{@code month} (-1 =
 * current month) choose the first month.
 */
public class CalendarFragment extends Fragment {
  static final String REQUEST_PICK_MONTH = "calendar_pick_month";

  private CalendarViewModel mCalendar;
  @Nullable private CalendarViewModel.Page mPage;
  /** Of the month or year shown; null while they are loaded. */
  @Nullable private CalendarViewModel.MonthEntries mMonth;
  @Nullable private CalendarViewModel.YearEntries mYear;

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
    view.findViewById(R.id.button_calendar_previous).setOnClickListener(v -> mCalendar.step(-1));
    view.findViewById(R.id.button_calendar_next).setOnClickListener(v -> mCalendar.step(+1));
    ((SwipeLayout) view.findViewById(R.id.swipe_calendar)).setOnSwipeListener(mCalendar::step);
    view.findViewById(R.id.button_calendar_title).setOnClickListener(v -> {
      if (mPage != null) {
        MonthYearPickerDialog.newInstance(mPage.year, mPage.month, mPage.yearView)
            .showOnce(getChildFragmentManager());
      }
    });
    view.findViewById(R.id.button_calendar_today).setOnClickListener(v -> {
      int today = Days.today();
      mCalendar.show(Days.year(today), Days.month(today));
    });
    // Clicks and not checks, because restoring the buttons after rotation checks them too.
    view.findViewById(R.id.button_calendar_month).setOnClickListener(v -> mCalendar.setYearView(false));
    view.findViewById(R.id.button_calendar_year).setOnClickListener(v -> mCalendar.setYearView(true));
    ((YearMoodsView) view.findViewById(R.id.year_calendar)).setOnDayListener(mCalendar::showDay);
    addWeekdayHeaders(view.findViewById(R.id.row_calendar_weekdays));
    addLegend(view.findViewById(R.id.legend_calendar));

    mCalendar.getPage().observe(getViewLifecycleOwner(), page -> {
      boolean otherView = mPage != null && mPage.yearView != page.yearView;
      mPage = page;
      render();
      if (otherView) scrollToStart();
    });
    mCalendar.getMonthEntries().observe(getViewLifecycleOwner(), month -> {
      mMonth = month;
      render();
    });
    mCalendar.getYearEntries().observe(getViewLifecycleOwner(), year -> {
      mYear = year;
      render();
    });
  }

  /** After Month | Year: to the highlighted day, or else to the top. */
  private void scrollToStart() {
    View view = requireView();
    view.findViewById(R.id.scroll_calendar).scrollTo(0, 0);
    if (mPage == null || mPage.yearView || mPage.highlight == 0) return;
    int cell = CalendarGrid.of(mPage.year, mPage.month, Calendar.getInstance().getFirstDayOfWeek())
        .cellOf(mPage.highlight);
    ViewGroup rows = view.findViewById(R.id.grid_calendar);
    View row = rows.getChildAt(cell / CalendarGrid.COLUMNS);
    row.post(() -> row.requestRectangleOnScreen(new Rect(0, 0, row.getWidth(), row.getHeight()), true));
  }

  @Override
  public void onStart() {
    super.onStart();
    render(); // another day may have begun
  }

  /** The seven weekday names, in the locale's order. */
  private void addWeekdayHeaders(@NonNull LinearLayout row) {
    Locale locale = Locale.getDefault();
    int firstDay = Calendar.getInstance().getFirstDayOfWeek();
    for (int weekday : CalendarGrid.weekdayOrder(firstDay)) {
      TextView label = new TextView(row.getContext());
      label.setText(DateLabels.shortWeekdayName(weekday, locale));
      label.setGravity(Gravity.CENTER);
      label.setMaxLines(1);
      TextViewCompat.setTextAppearance(label, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
      label.setTextColor(MaterialColors.getColor(row, com.google.android.material.R.attr.colorOnSurfaceVariant));
      row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }
  }

  /** The five faces with their names and "No mood", below both views. */
  private static void addLegend(@NonNull ViewGroup legend) {
    LayoutInflater inflater = LayoutInflater.from(legend.getContext());
    int size = legend.getResources().getDimensionPixelSize(R.dimen.calendar_legend_face);
    for (int mood = DiaryEntry.MOOD_MIN; mood <= DiaryEntry.MOOD_MAX + 1; mood++) {
      TextView item = (TextView) inflater.inflate(R.layout.item_calendar_legend, legend, false);
      boolean none = mood > DiaryEntry.MOOD_MAX;
      item.setText(none ? R.string.search_no_mood : MoodPicker.labelFor(mood));
      Drawable face = none ? MoodColours.outline(legend.getContext(), MaterialColors.getColor(legend,
              com.google.android.material.R.attr.colorOnSurfaceVariant))
          : MoodColours.face(legend.getContext(), mood);
      face.setBounds(0, 0, size, size);
      item.setCompoundDrawablesRelative(face, null, null, null);
      legend.addView(item);
    }
  }

  private void render() {
    View view = getView();
    if (mPage == null || view == null) return;
    boolean yearView = mPage.yearView;
    int today = Days.today();
    MaterialButtonToggleGroup views = view.findViewById(R.id.toggle_calendar);
    views.check(yearView ? R.id.button_calendar_year : R.id.button_calendar_month);
    view.findViewById(R.id.month_calendar).setVisibility(yearView ? View.GONE : View.VISIBLE);
    view.findViewById(R.id.year_view_calendar).setVisibility(yearView ? View.VISIBLE : View.GONE);

    String title = yearView ? String.valueOf(mPage.year)
        : DateLabels.monthYear(mPage.month, mPage.year, Locale.getDefault());
    MaterialButton titleButton = view.findViewById(R.id.button_calendar_title);
    titleButton.setText(title);
    titleButton.setContentDescription(getString(yearView ? R.string.calendar_year_title_description
        : R.string.calendar_title_description, title));
    view.findViewById(R.id.button_calendar_previous).setContentDescription(getString(
        yearView ? R.string.calendar_previous_year : R.string.calendar_previous_month));
    view.findViewById(R.id.button_calendar_next).setContentDescription(getString(
        yearView ? R.string.calendar_next_year : R.string.calendar_next_month));
    boolean now = mPage.year == Days.year(today) && (yearView || mPage.month == Days.month(today));
    view.findViewById(R.id.button_calendar_today).setVisibility(now ? View.INVISIBLE : View.VISIBLE);

    if (yearView) renderYear(view, title, today);
    else renderMonth(view, title, today);
  }

  private void renderYear(@NonNull View view, @NonNull String title, int today) {
    // Never the entries of another year while those of this one are loaded.
    boolean loaded = mYear != null && mYear.year == mPage.year;
    YearMoods moods = loaded ? mYear.moods : new YearMoods(mPage.year);
    ((YearMoodsView) view.findViewById(R.id.year_calendar)).setYear(mPage.year, moods, today);
    int entries = 0, days = 0;
    for (int month = 0; month < 12; month++) {
      entries += moods.entries(month);
      days += moods.daysWritten(month);
    }
    renderSummary(view, title, loaded, entries, days, moods.usualMood());
  }

  private void renderMonth(@NonNull View view, @NonNull String title, int today) {
    int year = mPage.year, month = mPage.month;
    boolean loaded = mMonth != null && mMonth.year == year && mMonth.month == month;
    List<EntryPreview> entries = loaded ? mMonth.entries : Collections.<EntryPreview>emptyList();
    YearMoods moods = YearMoods.ofMonth(year, entries);

    CalendarGrid grid = CalendarGrid.of(year, month, Calendar.getInstance().getFirstDayOfWeek());
    LinearLayout rows = view.findViewById(R.id.grid_calendar);
    // The cells stay for the same month, so that TalkBack keeps its place.
    String key = year + "/" + month + "/" + grid.firstDayOfWeek;
    if (!key.equals(rows.getTag())) {
      rows.setTag(key);
      rows.removeAllViews();
      LayoutInflater inflater = LayoutInflater.from(rows.getContext());
      for (int r = 0; r < grid.rows; r++) {
        LinearLayout row = new LinearLayout(rows.getContext());
        row.setBaselineAligned(false);
        for (int c = 0; c < CalendarGrid.COLUMNS; c++) {
          inflater.inflate(R.layout.item_calendar_day, row, true);
        }
        rows.addView(row);
      }
    }
    for (int cell = 0; cell < grid.cellCount(); cell++) {
      ViewGroup row = (ViewGroup) rows.getChildAt(cell / CalendarGrid.COLUMNS);
      bindDay(row.getChildAt(cell % CalendarGrid.COLUMNS), grid.dayAt(cell), moods, entries, today);
    }
    renderSummary(view, title, loaded, moods.entries(month), moods.daysWritten(month),
        moods.usualMood(month));
  }

  /** "18 entries on 17 days, mostly Good". */
  private void renderSummary(@NonNull View view, @NonNull String title, boolean loaded, int entries,
                             int days, int usualMood) {
    TextView summary = view.findViewById(R.id.text_calendar_summary);
    if (!loaded) return; // the old one for a moment, so that TalkBack doesn't read "No entries"
    if (entries == 0) {
      summary.setText(getString(R.string.calendar_month_none, title));
      return;
    }
    String text = getResources().getQuantityString(R.plurals.calendar_month_summary, entries, days,
        entries);
    summary.setText(usualMood == YearMoods.NONE ? text
        : getString(R.string.calendar_year_mostly, text, getString(MoodPicker.labelFor(usualMood))));
  }

  /** @param day 0 for a cell before the 1st or after the last day */
  private void bindDay(@NonNull View cell, int day, @NonNull YearMoods moods,
                       @NonNull List<EntryPreview> monthEntries, int today) {
    if (day == 0) {
      cell.setVisibility(View.INVISIBLE);
      return;
    }
    Locale locale = Locale.getDefault();
    int year = mPage.year, month = mPage.month;
    int entries = moods.entries(month, day), mood = moods.mood(month, day);
    boolean isToday = Days.number(year, month, day) == today;

    TextView number = cell.findViewById(R.id.text_calendar_day);
    number.setText(String.format(locale, "%d", day));
    boolean highlighted = day == mPage.highlight;
    cell.setBackgroundResource(highlighted ? R.drawable.bg_calendar_highlight : 0);
    int plain = MaterialColors.getColor(cell, highlighted
        ? com.google.android.material.R.attr.colorOnPrimaryContainer
        : com.google.android.material.R.attr.colorOnSurface);
    number.setTextColor(mood != YearMoods.NONE ? MoodColours.on(cell.getContext()) : plain);
    if (mood != YearMoods.NONE) {
      number.setBackground(MoodColours.circle(MoodColours.of(cell.getContext(), mood)));
    } else {
      number.setBackground(entries > 0 ? MoodColours.outline(cell.getContext(), plain) : null);
    }
    cell.findViewById(R.id.ring_calendar_today).setVisibility(isToday ? View.VISIBLE : View.GONE);
    fitCircle(number);

    // "December 12, Good, 2 entries"
    StringBuilder label = new StringBuilder(DateLabels.dayMonth(year, month, day, locale));
    if (isToday) label = new StringBuilder(getString(R.string.calendar_day_today, label));
    if (mood != YearMoods.NONE) label.append(", ").append(getString(MoodPicker.labelFor(mood)));
    if (entries > 0) {
      label.append(", ").append(
          getResources().getQuantityString(R.plurals.entry_count, entries, entries));
    }
    cell.setContentDescription(label);
    cell.setSelected(highlighted);
    cell.setOnClickListener(v -> {
      List<EntryPreview> onDay = entriesOn(monthEntries, day);
      if (onDay.size() == 1) {
        NavHelper.navigate(this, CalendarFragmentDirections.viewEntryAction(onDay.get(0).id));
      } else {
        showDaySheet(year, month, day);
      }
    });
    cell.setOnLongClickListener(v -> showDaySheet(year, month, day));
    ViewCompat.replaceAccessibilityAction(cell, AccessibilityActionCompat.ACTION_LONG_CLICK,
        getString(R.string.calendar_open_day), null);
  }

  /** Keeps the circle round and as large as the number needs when the font is large. */
  private static void fitCircle(@NonNull TextView number) {
    Resources res = number.getResources();
    int size = Math.max(res.getDimensionPixelSize(R.dimen.calendar_day_circle),
        Math.min(res.getDimensionPixelSize(R.dimen.calendar_day_circle_max),
            Math.round(number.getPaint().measureText("30") * 1.5f)));
    ViewGroup.LayoutParams params = number.getLayoutParams();
    if (params.width == size) return;
    params.width = size;
    params.height = size;
    number.setLayoutParams(params);
  }

  private boolean showDaySheet(int year, int month, int day) {
    CalendarDaySheet.newInstance(year, month, day).showOnce(getChildFragmentManager());
    return true;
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
