package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Fills the cards of the statistics screen ({@code fragment_stats.xml}) from {@link DiaryStats} and
 * puts them in the order of {@link StatsLayout}. The cards stay the same views when the figures
 * change, so the screen doesn't jump and TalkBack keeps its place.
 */
final class StatsCards {

  /** What a tap leads to. */
  interface Listener {
    void onOpenEntries(@NonNull SearchFilter filter);

    void onOpenSilence(@NonNull DiaryStats stats);

    void onHideWord(@NonNull String word);

    void onShowHiddenWords();

    void onShowAllTags();
  }

  /** The entries behind a bar; null if there are none. */
  private interface BarFilter {
    @Nullable
    SearchFilter of(int bar);
  }

  private static final int TAG_BARS_DP = 32;

  private final Context mContext;
  private final Resources mResources;
  private final LayoutInflater mInflater;
  private final Locale mLocale = Locale.getDefault();
  private final NumberFormat mNumbers = NumberFormat.getIntegerInstance(mLocale);
  private final StatsLabels mLabels;
  private final LinearLayout mCards;
  private final TextView mMessage;
  private final StatsViewModel mState;
  private final Listener mListener;

  StatsCards(@NonNull LinearLayout cards, @NonNull StatsViewModel state, @NonNull Listener listener) {
    mContext = cards.getContext();
    mResources = cards.getResources();
    mInflater = LayoutInflater.from(mContext);
    mLabels = new StatsLabels(mResources);
    mCards = cards;
    mMessage = cards.findViewById(R.id.text_stats_message);
    mState = state;
    mListener = listener;
  }

  void show(@NonNull DiaryStats stats, @NonNull StatsLayout layout, int hiddenWords) {
    order(layout);
    bindTotals(stats);
    bindYears(stats);
    if (stats.entries > 0) {
      bindLength(stats);
      bindMoods(stats);
      bindWeekdays(stats);
      bindWords(stats, hiddenWords);
      bindTags(stats);
    }
    for (StatsLayout.Card card : StatsLayout.Card.values()) {
      mCards.findViewById(card.view).setVisibility(
          layout.isShown(card) && hasContent(card, stats) ? View.VISIBLE : View.GONE);
    }
    boolean allHidden = layout.isEverythingHidden();
    mMessage.setText(allHidden ? R.string.stats_all_hidden : R.string.stats_period_empty);
    mMessage.setVisibility(allHidden || stats.entries == 0 ? View.VISIBLE : View.GONE);
  }

  private static boolean hasContent(@NonNull StatsLayout.Card card, @NonNull DiaryStats stats) {
    switch (card) {
      case TOTALS:
      case YEARS:
        return true;
      case MOODS:
        return stats.entriesWithMood > 0;
      case WEEKDAYS:
        return stats.mostActiveWeekday != 0;
      case TAGS:
        return !stats.tags.isEmpty();
      default:
        return stats.entries > 0;
    }
  }

  /** Puts the cards in order, only if they aren't yet. */
  private void order(@NonNull StatsLayout layout) {
    int place = 0;
    for (StatsLayout.Card card : layout.order()) {
      View view = mCards.findViewById(card.view);
      if (mCards.getChildAt(place) != view) {
        mCards.removeView(view);
        mCards.addView(view, place);
      }
      place++;
    }
  }

  // --- Totals ------------------------------------------------------------------------------------

  private void bindTotals(@NonNull DiaryStats stats) {
    GridLayout grid = mCards.findViewById(R.id.grid_stat_tiles);
    SearchFilter all = SearchFilter.NONE.withDates(stats.from, stats.to);
    bindTile(grid, 0, R.string.stats_entries, mNumbers.format(stats.entries), null, null,
        stats.entries == 0 ? null : () -> mListener.onOpenEntries(all), R.string.stats_open_entries);
    bindTile(grid, 1, R.string.stats_words, mNumbers.format(stats.words), null, null,
        stats.entries == 0 ? null : () -> mListener.onOpenEntries(all), R.string.stats_open_entries);
    bindStreak(grid, 2, R.string.stats_longest_streak, stats.longestStreak);
    bindSilence(grid, 3, stats);
    bindTile(grid, 4, R.string.stats_favourites, mNumbers.format(stats.favourites), null, null,
        stats.favourites == 0 ? null
            : () -> mListener.onOpenEntries(all.withFavoritesOnly(true)), R.string.stats_open_entries);
    bindStreak(grid, 5, R.string.stats_current_streak, stats.currentStreak);
  }

  private void bindStreak(@NonNull GridLayout grid, int place, @StringRes int name, @NonNull DayRun run) {
    SearchFilter days = SearchFilter.NONE.withDates(Days.fromEpochDay(run.from),
        Days.fromEpochDay(run.to));
    bindTile(grid, place, name, mLabels.count(run.days()), null, partOf(run),
        run.days() == 0 ? null : () -> mListener.onOpenEntries(days), R.string.stats_open_entries);
  }

  private void bindSilence(@NonNull GridLayout grid, int place, @NonNull DiaryStats stats) {
    DayRun silence = stats.silence;
    if (silence == null) {
      bindTile(grid, place, R.string.stats_silence, mResources.getString(R.string.stats_no_value),
          mResources.getString(R.string.stats_no_value_description), null, null, 0);
    } else if (silence.days() == 0) {
      bindTile(grid, place, R.string.stats_silence, mResources.getString(R.string.stats_silence_none),
          null, null, null, 0);
    } else {
      String detail = mLabels.days(silence, stats.period);
      if (silence.isCut()) detail += ", " + partOf(silence);
      bindTile(grid, place, R.string.stats_silence, mLabels.count(silence.days()), null, detail,
          () -> mListener.onOpenSilence(stats), R.string.stats_open_silence);
    }
  }

  @Nullable
  private String partOf(@NonNull DayRun run) {
    return !run.isCut() ? null
        : mResources.getQuantityString(R.plurals.stats_part_of, run.wholeDays(), run.wholeDays());
  }

  /**
   * @param spokenValue read in place of {@code value}, or null
   * @param open        what a tap does, or null
   * @param openLabel   the tap for TalkBack ("double-tap to …")
   */
  private void bindTile(@NonNull GridLayout grid, int place, @StringRes int name,
                        @NonNull String value, @Nullable String spokenValue, @Nullable String detail,
                        @Nullable Runnable open, @StringRes int openLabel) {
    while (grid.getChildCount() <= place) addTile(grid);
    View tile = grid.getChildAt(place);
    String label = mResources.getString(name);
    ((TextView) tile.findViewById(R.id.text_stat_label)).setText(label);
    ((TextView) tile.findViewById(R.id.text_stat_value)).setText(value);
    TextView detailView = tile.findViewById(R.id.text_stat_detail);
    detailView.setText(detail);
    detailView.setVisibility(detail == null ? View.GONE : View.VISIBLE);
    tile.setContentDescription(label + ": " + (spokenValue == null ? value : spokenValue)
        + (detail == null ? "" : ", " + detail));
    setOpen(tile, open, openLabel);
  }

  private void addTile(@NonNull GridLayout grid) {
    View tile = mInflater.inflate(R.layout.item_stat_tile, grid, false);
    GridLayout.LayoutParams params = new GridLayout.LayoutParams(
        GridLayout.spec(GridLayout.UNDEFINED, GridLayout.FILL),
        GridLayout.spec(GridLayout.UNDEFINED, 1f));
    params.width = 0;
    int margin = mResources.getDimensionPixelSize(R.dimen.list_spacing) / 2;
    params.setMargins(margin, margin, margin, margin);
    grid.addView(tile, params);
  }

  private void setOpen(@NonNull View view, @Nullable Runnable open, @StringRes int openLabel) {
    view.setOnClickListener(open == null ? null : v -> open.run());
    view.setClickable(open != null);
    view.setFocusable(true); // also without a tap, so that TalkBack reads it as one element
    // Without a label the action is removed.
    ViewCompat.replaceAccessibilityAction(view, AccessibilityActionCompat.ACTION_CLICK,
        open == null ? null : mResources.getString(openLabel), null);
  }

  // --- Charts ------------------------------------------------------------------------------------

  private void bindYears(@NonNull DiaryStats stats) {
    StatsPeriod period = stats.period;
    List<StatsBarChartView.Bar> bars = new ArrayList<>();
    int preset = stats.years.size() - 1;
    boolean anySelected = false;
    for (DiaryStats.YearCount year : stats.years) {
      if (year.selected) {
        preset = bars.size();
        anySelected = true;
      }
      bars.add(new StatsBarChartView.Bar(String.valueOf(year.year),
          entries(mLabels.year(year, period), year.entries), year.entries,
          mNumbers.format(year.entries), year.selected || period.kind == StatsPeriod.Kind.ALL));
    }
    if (!anySelected && period.kind != StatsPeriod.Kind.ALL) preset = -1;
    String hint;
    if (period.kind == StatsPeriod.Kind.MONTH) {
      hint = mResources.getString(R.string.stats_years_month,
          DateLabels.monthName(Days.month(period.from), mLocale));
    } else {
      hint = mResources.getString(period.comparesWholeYears()
          ? R.string.stats_years_whole : R.string.stats_years_dates);
    }
    bindChart(StatsLayout.Card.YEARS, hint, bars, preset, bar -> {
      DiaryStats.YearCount year = stats.years.get(bar);
      return year.entries == 0 ? null : SearchFilter.NONE.withDates(year.from, year.to);
    });
  }

  private void bindLength(@NonNull DiaryStats stats) {
    List<StatsBarChartView.Bar> bars = new ArrayList<>();
    for (StatsStep step : stats.steps) {
      String name = mLabels.step(step, stats.period.today);
      int average = step.averageWords();
      bars.add(new StatsBarChartView.Bar(mLabels.shortStep(step, stats.period),
          step.entries == 0 ? mResources.getString(R.string.stats_bar_none, name)
              : mResources.getQuantityString(R.plurals.stats_bar_words, average, name, average),
          step.entries == 0 ? -1 : (double) step.words / step.entries,
          mNumbers.format(average), true));
    }
    int average = (int) Math.round((double) stats.words / stats.entries);
    bindChart(StatsLayout.Card.LENGTH,
        mResources.getQuantityString(R.plurals.stats_length_average, average, average), bars, -1,
        bar -> stepFilter(stats, bar, stats.steps.get(bar).entries));
  }

  @Nullable
  private static SearchFilter stepFilter(@NonNull DiaryStats stats, int step, int entries) {
    StatsStep dates = stats.steps.get(step);
    return entries == 0 ? null
        : SearchFilter.NONE.withDates(dates.from, Math.min(dates.to, stats.period.today));
  }

  private void bindWeekdays(@NonNull DiaryStats stats) {
    List<StatsBarChartView.Bar> bars = new ArrayList<>();
    int[] weekdays = CalendarGrid.weekdayOrder(Calendar.getInstance().getFirstDayOfWeek());
    int preset = -1;
    for (int weekday : weekdays) {
      int count = stats.weekdayCounts[weekday - 1];
      if (weekday == stats.mostActiveWeekday) preset = bars.size();
      bars.add(new StatsBarChartView.Bar(DateLabels.shortWeekdayName(weekday, mLocale),
          entries(DateLabels.weekdayName(weekday, mLocale), count), count, mNumbers.format(count), true));
    }
    bindChart(StatsLayout.Card.WEEKDAYS, null, bars, preset, bar ->
        stats.weekdayCounts[weekdays[bar] - 1] == 0 ? null
            : SearchFilter.NONE.withDates(stats.from, stats.to).withWeekday(weekdays[bar]));
  }

  /** "March 2026: 12 entries". */
  @NonNull
  private String entries(@NonNull String name, int count) {
    return count == 0 ? mResources.getString(R.string.stats_bar_none, name)
        : mResources.getQuantityString(R.plurals.stats_bar_entries, count, name, count);
  }

  /** @param preset the bar that is chosen until the user chooses one, or -1 */
  private void bindChart(@NonNull StatsLayout.Card card, @Nullable String hint,
                         @NonNull List<StatsBarChartView.Bar> bars, int preset,
                         @NonNull BarFilter filter) {
    View view = mCards.findViewById(card.view);
    ((TextView) view.findViewById(R.id.text_stats_card_title)).setText(card.name);
    TextView hintView = view.findViewById(R.id.text_stats_card_hint);
    hintView.setText(hint);
    hintView.setVisibility(hint == null ? View.GONE : View.VISIBLE);
    int saved = mState.chosenBar(card);
    int chosen = saved >= 0 && saved < bars.size() ? saved : preset;
    StatsBarChartView chart = view.findViewById(R.id.chart_stats);
    chart.setBars(bars, 0, chosen);
    chart.setOnBarChosenListener(bar -> {
      mState.choose(card, String.valueOf(bar));
      showChosen(view, bars.get(bar).description, filter.of(bar));
    });
    if (chosen < 0) showChosen(view, null, null);
    else showChosen(view, bars.get(chosen).description, filter.of(chosen));
  }

  /** The chosen bar in words, and "See entries" if it has any. */
  private void showChosen(@NonNull View card, @Nullable String description,
                          @Nullable SearchFilter filter) {
    TextView text = card.findViewById(R.id.text_stats_chosen);
    if (description == null) description = mResources.getString(R.string.stats_tap_bar);
    if (!description.contentEquals(text.getText())) text.setText(description); // TalkBack reads it
    View button = card.findViewById(R.id.button_stats_see_entries);
    // Keeps its space, so that nothing moves while a finger goes over the bars.
    button.setVisibility(filter == null ? View.INVISIBLE : View.VISIBLE);
    button.setOnClickListener(filter == null ? null : v -> mListener.onOpenEntries(filter));
  }

  // --- Moods, words and tags -----------------------------------------------------------------------

  private void bindMoods(@NonNull DiaryStats stats) {
    View card = mCards.findViewById(StatsLayout.Card.MOODS.view);
    ((TextView) card.findViewById(R.id.text_stats_card_hint)).setText(mResources.getQuantityString(
        R.plurals.stats_moods_hint, stats.entriesWithMood, stats.entriesWithMood));
    ViewGroup rows = card.findViewById(R.id.rows_stats_moods);
    for (int i = 0; i < DiaryEntry.MOOD_MAX; i++) {
      if (rows.getChildCount() == i) mInflater.inflate(R.layout.item_stat_mood, rows, true);
      View row = rows.getChildAt(i);
      int mood = DiaryEntry.MOOD_MAX - i; // best first
      int count = stats.moodCounts[mood - 1];
      String name = mResources.getString(MoodPicker.labelFor(mood));
      ((TextView) row.findViewById(R.id.text_mood_label)).setText(name);
      ((TextView) row.findViewById(R.id.text_mood_count)).setText(mNumbers.format(count));
      LinearProgressIndicator bar = row.findViewById(R.id.progress_mood);
      bar.setProgress(stats.entriesWithMood == 0 ? 0 : Math.round(100f * count / stats.entriesWithMood));
      row.setContentDescription(entries(name, count));
      setOpen(row, count == 0 ? null : () -> mListener.onOpenEntries(SearchFilter.NONE
          .withDates(stats.from, stats.to).withMoods(Collections.singleton(mood))),
          R.string.stats_open_entries);
    }
  }

  private void bindWords(@NonNull DiaryStats stats, int hiddenWords) {
    View card = mCards.findViewById(StatsLayout.Card.WORDS.view);
    PeriodWords words = stats.periodWords;
    boolean mostUsed = words.kind == PeriodWords.Kind.MOST_USED
        || stats.period.kind == StatsPeriod.Kind.ALL;
    ((TextView) card.findViewById(R.id.text_stats_card_title))
        .setText(mostUsed ? R.string.stats_card_words_all : R.string.stats_card_words);
    TextView hint = card.findViewById(R.id.text_stats_card_hint);
    if (words.kind == PeriodWords.Kind.TOO_FEW_ENTRIES) hint.setText(R.string.stats_words_too_few);
    else if (words.words.isEmpty()) hint.setText(R.string.stats_words_none);
    else hint.setText(mostUsed ? R.string.stats_words_all_hint : R.string.stats_words_hint);

    ChipGroup chips = card.findViewById(R.id.chips_stats_words);
    chips.removeAllViews();
    chips.setVisibility(words.words.isEmpty() ? View.GONE : View.VISIBLE);
    for (PeriodWords.Word word : words.words) {
      Chip chip = (Chip) mInflater.inflate(R.layout.item_stat_word, chips, false);
      chip.setText(word.spelling);
      chip.setContentDescription(mResources.getQuantityString(R.plurals.stats_word_description,
          word.entries, word.spelling, word.entries));
      setOpen(chip, () -> mListener.onOpenEntries(SearchFilter.NONE
          .withDates(stats.from, stats.to).withWord(word.word)), R.string.stats_open_entries);
      chip.setOnLongClickListener(v -> {
        PopupMenu menu = new PopupMenu(mContext, v);
        menu.getMenu().add(R.string.stats_hide_word);
        menu.setOnMenuItemClickListener(item -> {
          mListener.onHideWord(word.word);
          return true;
        });
        menu.show();
        return true;
      });
      ViewCompat.replaceAccessibilityAction(chip, AccessibilityActionCompat.ACTION_LONG_CLICK,
          mResources.getString(R.string.stats_hide_word), (v, arguments) -> {
            mListener.onHideWord(word.word);
            return true;
          });
      chips.addView(chip);
    }

    MaterialButton hidden = card.findViewById(R.id.button_stats_hidden_words);
    hidden.setVisibility(hiddenWords == 0 ? View.GONE : View.VISIBLE);
    hidden.setText(mResources.getQuantityString(R.plurals.stats_hidden_words, hiddenWords, hiddenWords));
    hidden.setOnClickListener(v -> mListener.onShowHiddenWords());
  }

  private void bindTags(@NonNull DiaryStats stats) {
    View card = mCards.findViewById(StatsLayout.Card.TAGS.view);
    List<DiaryStats.TagCount> tags =
        stats.tags.subList(0, Math.min(DiaryStats.MAX_TAG_LINES, stats.tags.size()));
    ViewGroup rows = card.findViewById(R.id.rows_stats_tags);
    rows.removeAllViews();
    int most = 1; // the same scale for all lines
    for (DiaryStats.TagCount tag : tags) for (int n : tag.perStep) most = Math.max(most, n);
    String saved = mState.chosen(StatsLayout.Card.TAGS);
    showChosen(card, null, null);

    List<StatsBarChartView> charts = new ArrayList<>();
    for (DiaryStats.TagCount tag : tags) {
      View row = mInflater.inflate(R.layout.item_stat_tag, rows, false);
      TextView name = row.findViewById(R.id.text_stat_tag);
      name.setText(tag.tag);
      name.setContentDescription(entries(tag.tag, tag.entries));
      setOpen(name, () -> mListener.onOpenEntries(tagFilter(tag)
          .withDates(stats.from, stats.to)), R.string.stats_open_entries);
      StatsBarChartView chart = row.findViewById(R.id.chart_stat_tag);
      chart.setCompact(TAG_BARS_DP, false);
      List<StatsBarChartView.Bar> bars = new ArrayList<>();
      int chosen = -1;
      for (int i = 0; i < tag.perStep.length; i++) {
        String step = mResources.getString(R.string.stats_tag_step, tag.tag,
            mLabels.step(stats.steps.get(i), stats.period.today));
        bars.add(new StatsBarChartView.Bar("", entries(step, tag.perStep[i]), tag.perStep[i], "", true));
        if (tagChoice(tag, i).equals(saved)) chosen = i;
      }
      chart.setBars(bars, most, chosen);
      chart.setOnBarChosenListener(bar -> {
        mState.choose(StatsLayout.Card.TAGS, tagChoice(tag, bar));
        for (StatsBarChartView other : charts) if (other != chart) other.setChosen(-1);
        showChosen(card, bars.get(bar).description, tagStepFilter(stats, tag, bar));
      });
      if (chosen >= 0) {
        showChosen(card, bars.get(chosen).description, tagStepFilter(stats, tag, chosen));
      }
      charts.add(chart);
      rows.addView(row);
    }
    rows.addView(tagNames(stats, rows));

    View all = card.findViewById(R.id.button_stats_all_tags);
    all.setVisibility(stats.tags.size() > tags.size() ? View.VISIBLE : View.GONE);
    all.setOnClickListener(v -> mListener.onShowAllTags());
  }

  /** The names of the steps, once below all tags. TalkBack has them with each bar. */
  @NonNull
  private View tagNames(@NonNull DiaryStats stats, @NonNull ViewGroup rows) {
    View row = mInflater.inflate(R.layout.item_stat_tag, rows, false);
    row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    ((TextView) row.findViewById(R.id.text_stat_tag)).setMinHeight(0);
    StatsBarChartView chart = row.findViewById(R.id.chart_stat_tag);
    chart.setFocusable(false);
    chart.setCompact(0, true);
    List<StatsBarChartView.Bar> names = new ArrayList<>();
    for (StatsStep step : stats.steps) {
      names.add(new StatsBarChartView.Bar(mLabels.shortStep(step, stats.period), "", -1, "", false));
    }
    chart.setBars(names, 1, -1);
    return row;
  }

  @NonNull
  private static String tagChoice(@NonNull DiaryStats.TagCount tag, int bar) {
    return bar + " " + Tags.key(tag.tag);
  }

  @NonNull
  static SearchFilter tagFilter(@NonNull DiaryStats.TagCount tag) {
    return SearchFilter.NONE.withTags(Collections.singletonList(tag.tag), SearchFilter.TagMode.ANY);
  }

  @Nullable
  private static SearchFilter tagStepFilter(@NonNull DiaryStats stats, @NonNull DiaryStats.TagCount tag,
                                            int bar) {
    SearchFilter step = stepFilter(stats, bar, tag.perStep[bar]);
    return step == null ? null : tagFilter(tag).withDates(step.from, step.to);
  }
}
