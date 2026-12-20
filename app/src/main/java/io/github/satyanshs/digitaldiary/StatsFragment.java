package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.NumberFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Statistics screen (nav destination {@code statsFragment}, home toolbar overflow "Statistics").
 *
 * <p>Tiles: entries, words (approximate), entries this year, favourites, current and longest
 * streak (see {@link StreakCalculator}); then the most active weekday, entries per month of the
 * current year ({@link MonthBarChartView}) and, if any entry has a mood, the mood breakdown.
 * An empty diary shows an empty state instead.
 *
 * <p>Data: {@link AppViewModel#statsRows()} (no entry text is loaded), reduced by
 * {@link DiaryStats}. Everything is recomputed when the data changes.
 */
public class StatsFragment extends Fragment {
  private AppViewModel mViewModel;

  public StatsFragment() {
    super(R.layout.fragment_stats);
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mViewModel.statsRows().observe(getViewLifecycleOwner(), rows -> show(view, rows));
  }

  private void show(@NonNull View view, @Nullable List<EntryStat> rows) {
    Calendar today = Calendar.getInstance();
    DiaryStats stats = DiaryStats.compute(rows == null ? java.util.Collections.<EntryStat>emptyList() : rows,
        today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));
    boolean empty = stats.totalEntries == 0;
    view.findViewById(R.id.scroll_stats).setVisibility(empty ? View.GONE : View.VISIBLE);
    view.findViewById(R.id.empty_stats).setVisibility(empty ? View.VISIBLE : View.GONE);
    if (empty) return;

    Locale locale = Locale.getDefault();
    NumberFormat numbers = NumberFormat.getIntegerInstance(locale);

    GridLayout tiles = view.findViewById(R.id.grid_stat_tiles);
    tiles.removeAllViews();
    addTile(tiles, numbers.format(stats.totalEntries), getString(R.string.stats_entries));
    addTile(tiles, numbers.format(stats.totalWords), getString(R.string.stats_words));
    addTile(tiles, numbers.format(stats.entriesThisYear), getString(R.string.stats_this_year));
    addTile(tiles, numbers.format(stats.favourites), getString(R.string.stats_favourites));
    addTile(tiles, days(stats.currentStreak), getString(R.string.stats_current_streak));
    addTile(tiles, days(stats.longestStreak), getString(R.string.stats_longest_streak));

    TextView mostActive = view.findViewById(R.id.text_stats_most_active);
    int weekday = stats.mostActiveWeekday;
    if (weekday == 0) {
      mostActive.setText(R.string.entry_count_none);
    } else {
      int count = stats.weekdayCounts[weekday - 1];
      mostActive.setText(getResources().getQuantityString(R.plurals.stats_most_active_value, count,
          DateLabels.weekdayName(weekday, locale), count));
    }

    ((TextView) view.findViewById(R.id.text_stats_chart_title))
        .setText(getString(R.string.stats_per_month, stats.year));
    MonthBarChartView chart = view.findViewById(R.id.chart_stats_months);
    chart.setData(stats.monthCounts, today.get(Calendar.MONTH));
    StringBuilder description = new StringBuilder();
    for (int month = 0; month < 12; month++) {
      if (description.length() > 0) description.append(", ");
      description.append(getString(R.string.stats_chart_month,
          DateLabels.monthName(month, locale), stats.monthCounts[month]));
    }
    chart.setContentDescription(getString(R.string.stats_chart_description, stats.year, description));

    View moodCard = view.findViewById(R.id.card_stats_moods);
    moodCard.setVisibility(stats.entriesWithMood > 0 ? View.VISIBLE : View.GONE);
    if (stats.entriesWithMood > 0) {
      ((TextView) view.findViewById(R.id.text_stats_moods_hint)).setText(getResources()
          .getQuantityString(R.plurals.stats_moods_hint, stats.entriesWithMood, stats.entriesWithMood));
      ViewGroup moodRows = view.findViewById(R.id.rows_stats_moods);
      moodRows.removeAllViews();
      LayoutInflater inflater = LayoutInflater.from(moodRows.getContext());
      // Best mood first.
      for (int mood = DiaryEntry.MOOD_MAX; mood >= DiaryEntry.MOOD_MIN; mood--) {
        int count = stats.moodCounts[mood - 1];
        View row = inflater.inflate(R.layout.item_stat_mood, moodRows, false);
        String label = getString(SearchFragment.moodLabelRes(mood));
        ((TextView) row.findViewById(R.id.text_mood_label)).setText(label);
        ((TextView) row.findViewById(R.id.text_mood_count)).setText(numbers.format(count));
        LinearProgressIndicator bar = row.findViewById(R.id.progress_mood);
        bar.setProgress(Math.round(100f * count / stats.entriesWithMood));
        row.setContentDescription(label + ": " + numbers.format(count));
        row.setFocusable(true);
        moodRows.addView(row);
      }
    }
  }

  @NonNull
  private String days(int count) {
    return getResources().getQuantityString(R.plurals.stats_days, count, count);
  }

  private void addTile(@NonNull GridLayout grid, @NonNull String value, @NonNull String label) {
    View tile = LayoutInflater.from(grid.getContext()).inflate(R.layout.item_stat_tile, grid, false);
    ((TextView) tile.findViewById(R.id.text_stat_value)).setText(value);
    ((TextView) tile.findViewById(R.id.text_stat_label)).setText(label);
    tile.setContentDescription(label + ": " + value);
    tile.setFocusable(true);
    GridLayout.LayoutParams params = new GridLayout.LayoutParams(
        GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
    params.width = 0;
    int margin = getResources().getDimensionPixelSize(R.dimen.list_spacing) / 2;
    params.setMargins(margin, margin, margin, margin);
    grid.addView(tile, params);
  }
}
