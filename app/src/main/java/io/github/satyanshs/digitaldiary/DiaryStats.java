package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.Calendar;
import java.util.List;

/**
 * The figures of the statistics screen ({@link StatsFragment}), computed from
 * {@link AppViewModel#statsRows()} (one {@link EntryStat} per day entry, no text). Pure Java,
 * JVM-tested in {@code DiaryStatsTest}.
 *
 * <p>Rows with an impossible date (e.g. 31 February from an old import) are counted in the
 * totals but left out of everything that needs a real day (streaks, weekdays).
 */
public final class DiaryStats {
  /** All day entries. */
  public final int totalEntries;
  /** Sum of the approximate word counts ({@link EntryStat#wordCount}). */
  public final long totalWords;
  /** Entries dated in the current year. */
  public final int entriesThisYear;
  /** Starred entries. */
  public final int favourites;
  /** See {@link StreakCalculator}. */
  public final int currentStreak;
  public final int longestStreak;
  /** Entries per weekday; index = {@link Calendar#SUNDAY} - 1 .. {@link Calendar#SATURDAY} - 1. */
  public final int[] weekdayCounts = new int[7];
  /**
   * Weekday with the most entries ({@link Calendar#SUNDAY}..{@link Calendar#SATURDAY}), the
   * earliest in Sunday-first order on a tie; 0 if there are no entries.
   */
  public final int mostActiveWeekday;
  /** The year of {@link #monthCounts} (the current year). */
  public final int year;
  /** Entries per month (0-based index) of {@link #year}. */
  public final int[] monthCounts = new int[12];
  /** Entries per mood; index = mood - 1 (mood 1-5). */
  public final int[] moodCounts = new int[DiaryEntry.MOOD_MAX];
  /** Entries that have a mood. */
  public final int entriesWithMood;

  private DiaryStats(@NonNull List<EntryStat> rows, int todayYear, int todayMonth, int todayDay) {
    year = todayYear;
    long words = 0;
    int thisYear = 0, favs = 0, withMood = 0, valid = 0;
    long[] days = new long[rows.size()];
    for (EntryStat row : rows) {
      words += Math.max(0, row.wordCount);
      if (row.favorite) favs++;
      if (row.mood != null && row.mood >= 1 && row.mood <= moodCounts.length) {
        moodCounts[row.mood - 1]++;
        withMood++;
      }
      if (row.year == todayYear) {
        thisYear++;
        if (row.month >= 0 && row.month <= 11) monthCounts[row.month]++;
      }
      if (CalendarGrid.isValidDate(row.year, row.month, row.day)) {
        long day = CalendarGrid.epochDay(row.year, row.month, row.day);
        days[valid++] = day;
        weekdayCounts[CalendarGrid.dayOfWeek(day) - 1]++;
      }
    }
    totalEntries = rows.size();
    totalWords = words;
    entriesThisYear = thisYear;
    favourites = favs;
    entriesWithMood = withMood;

    long[] validDays = new long[valid];
    System.arraycopy(days, 0, validDays, 0, valid);
    StreakCalculator.Streaks streaks = StreakCalculator.compute(validDays,
        CalendarGrid.epochDay(todayYear, todayMonth, todayDay));
    currentStreak = streaks.current;
    longestStreak = streaks.longest;

    int best = 0;
    for (int i = 0; i < 7; i++) {
      if (weekdayCounts[i] > 0 && (best == 0 || weekdayCounts[i] > weekdayCounts[best - 1])) {
        best = i + 1;
      }
    }
    mostActiveWeekday = best;
  }

  /**
   * @param rows       {@link AppViewModel#statsRows()}
   * @param todayMonth 0-based
   */
  @NonNull
  public static DiaryStats compute(@NonNull List<EntryStat> rows, int todayYear, int todayMonth,
                                   int todayDay) {
    return new DiaryStats(rows, todayYear, todayMonth, todayDay);
  }

  /** @return the largest of {@link #monthCounts} (0 if the year has no entries). */
  public int maxMonthCount() {
    int max = 0;
    for (int count : monthCounts) max = Math.max(max, count);
    return max;
  }
}
