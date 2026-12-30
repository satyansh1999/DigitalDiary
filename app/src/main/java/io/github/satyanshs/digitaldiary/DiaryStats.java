package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Every figure of the statistics screen ({@link StatsFragment}) for one {@link StatsPeriod}. Pure
 * Java, tested in {@code DiaryStatsTest}; takes a while for a large diary, so not on the main
 * thread.
 *
 * <p>Entries dated after today don't count until their day comes. Impossible dates (31 February
 * from an old import) count in their month, but not where a real day is needed: streaks, silence,
 * weekdays and charts by day.
 */
public final class DiaryStats {

  /** Tags that get a line in the chart. */
  static final int MAX_TAG_LINES = 5;

  /** The same period in one year of the diary. */
  public static final class YearCount {
    public final int year;
    /** Dates as {@link Days#number}, both included; {@link #to} is today while it is running. */
    public final int from;
    public final int to;
    public final int entries;
    /** The year that is shown now. */
    public final boolean selected;
    /** Still running, so it can become more. */
    public final boolean running;

    private YearCount(int year, int from, int to, int entries, boolean selected, boolean running) {
      this.year = year;
      this.from = from;
      this.to = to;
      this.entries = entries;
      this.selected = selected;
      this.running = running;
    }
  }

  /** A tag of the period. */
  public static final class TagCount {
    @NonNull public final String tag;
    /** Entries of the period with it. */
    public final int entries;
    /** Entries in each of {@link #steps}. */
    @NonNull public final int[] perStep;

    private TagCount(@NonNull TagUse use, int steps) {
      tag = use.tag;
      entries = use.count;
      perStep = new int[steps];
    }
  }

  @NonNull public final StatsPeriod period;
  /** First and last date that count, {@link Days#number}: the filter for Search. */
  public final int from;
  public final int to;
  /** Entries of the diary up to today; 0 = nothing to show at all. */
  public final int entriesInAll;

  public final int entries;
  public final long words;
  public final int favourites;
  /** Longest streak in the period; 0 days if there is none. */
  @NonNull public final DayRun longestStreak;
  /** As of today, whatever the period; 0 days if there is none. */
  @NonNull public final DayRun currentStreak;
  /**
   * Longest run of days without an entry, not before the first entry nor after today. 0 days = no
   * day missed; null = the period is before the first entry.
   */
  @Nullable public final DayRun silence;
  /** The entries around the silence in full; the later one is null while it goes on. */
  @Nullable public final UUID entryBeforeSilence;
  @Nullable public final UUID entryAfterSilence;

  /** Every year of the diary, oldest first. */
  @NonNull public final List<YearCount> years;
  @NonNull public final List<StatsStep> steps;
  /** Entries per mood; index = mood - 1. */
  @NonNull public final int[] moodCounts = new int[DiaryEntry.MOOD_MAX];
  public final int entriesWithMood;
  /** Entries per weekday; index = {@link Calendar#SUNDAY} - 1 to {@link Calendar#SATURDAY} - 1. */
  @NonNull public final int[] weekdayCounts = new int[7];
  /** Weekday with the most entries, the first of the week if several have; 0 without entries. */
  public final int mostActiveWeekday;
  @NonNull public final PeriodWords periodWords;
  /** Tags of the period, the most used first, then the most recently used. */
  @NonNull public final List<TagCount> tags;

  /** {@link #compute(List, WordIndex, StatsPeriod, int, Set)} without a word index to reuse. */
  @NonNull
  public static DiaryStats compute(@NonNull List<EntryRow> rows, @NonNull StatsPeriod period,
                                   int firstDayOfWeek, @NonNull Set<String> hiddenWords) {
    return compute(rows, new WordIndex(rows), period, firstDayOfWeek, hiddenWords);
  }

  /**
   * @param rows           every entry in reading order (oldest first)
   * @param index          the words of these rows
   * @param period         knows today's date too
   * @param firstDayOfWeek Calendar.SUNDAY to Calendar.SATURDAY
   * @param hiddenWords    folded words that are not shown
   */
  @NonNull
  static DiaryStats compute(@NonNull List<EntryRow> rows, @NonNull WordIndex index,
                            @NonNull StatsPeriod period, int firstDayOfWeek,
                            @NonNull Set<String> hiddenWords) {
    return new DiaryStats(rows, index, period, firstDayOfWeek, hiddenWords);
  }

  private DiaryStats(@NonNull List<EntryRow> rows, @NonNull WordIndex index,
                     @NonNull StatsPeriod period, int firstDayOfWeek,
                     @NonNull Set<String> hiddenWords) {
    this.period = period;
    List<EntryRow> all = new ArrayList<>();
    for (EntryRow row : rows) if (row.date() <= period.today) all.add(row);
    int[] dates = new int[all.size()];
    long[] realDays = new long[all.size()];
    int real = 0;
    for (int i = 0; i < dates.length; i++) {
      dates[i] = all.get(i).date();
      if (all.get(i).hasRealDate()) realDays[real++] = Days.toEpochDay(dates[i]);
    }
    Arrays.sort(dates);
    long[] days = distinct(Arrays.copyOf(realDays, real));

    entriesInAll = dates.length;
    int firstEntry = dates.length == 0 ? period.today : dates[0];
    from = period.kind == StatsPeriod.Kind.ALL ? firstEntry : period.from;
    to = period.to;

    // Entries of the period
    steps = StatsStep.of(period, firstEntry);
    List<EntryRow> here = new ArrayList<>();
    long wordSum = 0;
    int starred = 0, withMood = 0;
    for (EntryRow row : all) {
      int date = row.date();
      if (date < from || date > to) continue;
      here.add(row);
      wordSum += row.words();
      if (row.favorite) starred++;
      if (row.mood != null && DiaryEntry.isValidMood(row.mood)) {
        moodCounts[row.mood - 1]++;
        withMood++;
      }
      if (row.hasRealDate()) weekdayCounts[CalendarGrid.dayOfWeek(Days.toEpochDay(date)) - 1]++;
      int step = StatsStep.indexOf(steps, date);
      if (step >= 0) {
        steps.get(step).entries++;
        steps.get(step).words += row.words();
      }
    }
    entries = here.size();
    words = wordSum;
    favourites = starred;
    entriesWithMood = withMood;
    mostActiveWeekday = mostActive(weekdayCounts, firstDayOfWeek);

    // Streaks and silence
    long today = Days.toEpochDay(period.today);
    long first = period.kind == StatsPeriod.Kind.ALL && days.length > 0 ? days[0]
        : Days.toEpochDay(from);
    long last = StatsPeriod.lastRealDay(to);
    longestStreak = DayRun.longest(DayRun.written(days), first, last);
    int current = StreakCalculator.compute(days, today).current;
    long currentEnd = Arrays.binarySearch(days, today) >= 0 ? today : today - 1;
    currentStreak = current == 0 ? DayRun.NONE
        : DayRun.longest(DayRun.written(days), currentEnd - current + 1, currentEnd);
    if (days.length == 0 || last < days[0]) {
      silence = null;
    } else {
      silence = DayRun.longest(DayRun.silent(days, today), first, last);
    }
    UUID before = null, after = null;
    if (silence != null && silence.days() > 0) {
      int dayBefore = Days.fromEpochDay(silence.wholeFrom - 1);
      int dayAfter = Days.fromEpochDay(silence.wholeTo + 1);
      for (EntryRow row : all) {
        if (row.date() == dayBefore) before = row.id;
        if (row.date() == dayAfter && after == null) after = row.id;
      }
    }
    entryBeforeSilence = before;
    entryAfterSilence = after;

    years = dates.length == 0 ? Collections.<YearCount>emptyList() : years(period, dates);
    periodWords = PeriodWords.find(index, from, to, period.today, entries, entriesInAll, hiddenWords);
    tags = tags(here);
  }

  @NonNull
  private static long[] distinct(@NonNull long[] days) {
    Arrays.sort(days);
    int count = 0;
    for (int i = 0; i < days.length; i++) {
      if (i == 0 || days[i] != days[i - 1]) days[count++] = days[i];
    }
    return Arrays.copyOf(days, count);
  }

  private static int mostActive(@NonNull int[] counts, int firstDayOfWeek) {
    int best = 0;
    for (int weekday : CalendarGrid.weekdayOrder(firstDayOfWeek)) {
      if (counts[weekday - 1] > (best == 0 ? 0 : counts[best - 1])) best = weekday;
    }
    return best;
  }

  /**
   * Weeks and months are compared with the same dates or month of every year, own dates too unless
   * they are longer than a year; everything else as whole years. Years in which the dates are
   * still to come are left out.
   *
   * @param dates of all entries, sorted, at least one
   */
  @NonNull
  private static List<YearCount> years(@NonNull StatsPeriod period, @NonNull int[] dates) {
    boolean whole = period.comparesWholeYears();
    int start = whole ? 101 : period.from % 10000;
    int end = whole ? 1231 : period.end % 10000;
    // 28 December to 3 January belongs to the year in which it starts.
    int turn = whole ? 0 : Days.year(period.end) - Days.year(period.from);
    int firstYear = Days.year(dates[0]);
    if (turn > 0 && dates[0] <= firstYear * 10000 + end) firstYear--;
    int lastYear = Days.year(period.today);
    List<YearCount> years = new ArrayList<>();
    for (int y = Math.max(firstYear, lastYear - StatsStep.MAX_YEARS + 1); y <= lastYear; y++) {
      int from = y * 10000 + start, to = (y + turn) * 10000 + end;
      // 29 February in other years: the period starts on 1 March, or ends on 28 February.
      if (isLeapDayOfOtherYear(from)) from = Days.number(y, 2, 1);
      if (isLeapDayOfOtherYear(to)) to = Days.number(y + turn, 1, 28);
      if (from > period.today) continue;
      boolean selected = whole
          ? period.kind != StatsPeriod.Kind.ALL && y >= Days.year(period.from) && y <= Days.year(period.to)
          : y == Days.year(period.from);
      // Own dates that end today are complete.
      boolean running = period.today <= to
          && (whole || !selected || period.kind != StatsPeriod.Kind.OWN);
      int lastDay = Math.min(to, period.today);
      years.add(new YearCount(y, from, lastDay, between(dates, from, lastDay), selected, running));
    }
    return years;
  }

  private static boolean isLeapDayOfOtherYear(int number) {
    return number % 10000 == 229 && !CalendarGrid.isLeapYear(Days.year(number));
  }

  /** How many of the sorted {@code dates} are from {@code from} to {@code to}. */
  private static int between(@NonNull int[] dates, int from, int to) {
    int count = 0;
    for (int date : dates) if (date >= from && date <= to) count++;
    return count;
  }

  @NonNull
  private List<TagCount> tags(@NonNull List<EntryRow> here) {
    List<TagUse> uses = TagUse.of(here);
    Collections.sort(uses, (a, b) -> Integer.compare(b.count, a.count)); // keeps equal ones in order
    List<TagCount> counts = new ArrayList<>();
    for (TagUse use : uses) counts.add(new TagCount(use, steps.size()));
    for (EntryRow row : here) {
      int step = StatsStep.indexOf(steps, row.date());
      if (step < 0) continue;
      for (int i = 0; i < Math.min(MAX_TAG_LINES, counts.size()); i++) {
        if (row.tagKeys().contains(Tags.key(counts.get(i).tag))) counts.get(i).perStep[step]++;
      }
    }
    return counts;
  }
}
