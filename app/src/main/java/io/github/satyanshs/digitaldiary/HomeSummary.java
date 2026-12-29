package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The numbers on the home screen: days written this month, the current streak and how much there
 * is to look back on. Counts only, no diary text. Pure Java, tested in {@code HomeSummaryTest}.
 */
final class HomeSummary {
  final int entries;
  /** Days of the current month with at least one entry. */
  final int daysThisMonth;
  /** {@link StreakCalculator.Streaks#current}. */
  final int streak;
  final int onThisDay;
  /** Entries of this week in earlier years, without those of {@link #onThisDay}. */
  final int thisWeek;

  private HomeSummary(int entries, int daysThisMonth, int streak, int onThisDay, int thisWeek) {
    this.entries = entries;
    this.daysThisMonth = daysThisMonth;
    this.streak = streak;
    this.onThisDay = onThisDay;
    this.thisWeek = thisWeek;
  }

  /** @param today as {@link Days#number} */
  @NonNull
  static HomeSummary of(@NonNull List<EntryStat> rows, int today) {
    LookBack lookBack = new LookBack(today);
    Set<Integer> daysThisMonth = new HashSet<>();
    long[] epochDays = new long[rows.size()];
    int realDates = 0, onThisDay = 0, thisWeek = 0;
    for (EntryStat row : rows) {
      int date = Days.number(row.year, row.month, row.day);
      if (!Days.isRealDate(date)) continue; // 31 February, from old versions
      epochDays[realDates++] = Days.toEpochDay(date);
      if (date / 100 == today / 100) daysThisMonth.add(date);
      int part = lookBack.partOf(date);
      if (part == LookBack.THIS_DAY) onThisDay++;
      else if (part == LookBack.THIS_WEEK) thisWeek++;
    }
    int streak = StreakCalculator.compute(Arrays.copyOf(epochDays, realDates),
        Days.toEpochDay(today)).current;
    return new HomeSummary(rows.size(), daysThisMonth.size(), streak, onThisDay, thisWeek);
  }
}
