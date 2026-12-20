package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * Writing streaks: runs of consecutive calendar days with at least one entry, by entry date
 * (not by when it was written). Pure Java, JVM-tested in {@code StreakCalculatorTest}.
 *
 * <ul>
 *   <li><b>Longest</b>: the longest run anywhere in the diary.</li>
 *   <li><b>Current</b>: the run that ends today, or yesterday if there is no entry today yet (the
 *       streak is still alive until the day is over); otherwise 0. Entries dated in the future
 *       don't extend it.</li>
 * </ul>
 * Several entries on one day count once.
 */
public final class StreakCalculator {

  /** Result of {@link #compute}. */
  public static final class Streaks {
    /** Days in the run ending today or yesterday; 0 if none. */
    public final int current;
    /** Days in the longest run; 0 for an empty diary. */
    public final int longest;

    Streaks(int current, int longest) {
      this.current = current;
      this.longest = longest;
    }
  }

  private StreakCalculator() {}

  /**
   * @param epochDays days with entries ({@link CalendarGrid#epochDay}), in any order, duplicates
   *                  allowed; not modified
   * @param today     today's epoch day
   */
  @NonNull
  public static Streaks compute(@NonNull long[] epochDays, long today) {
    if (epochDays.length == 0) return new Streaks(0, 0);
    long[] days = epochDays.clone();
    Arrays.sort(days);

    int longest = 0;
    int run = 0;
    long previous = Long.MIN_VALUE;
    for (long day : days) {
      if (day == previous) continue;
      run = previous != Long.MIN_VALUE && day == previous + 1 ? run + 1 : 1;
      longest = Math.max(longest, run);
      previous = day;
    }

    long end;
    if (Arrays.binarySearch(days, today) >= 0) {
      end = today;
    } else if (Arrays.binarySearch(days, today - 1) >= 0) {
      end = today - 1;
    } else {
      return new Streaks(0, longest);
    }
    int current = 0;
    while (Arrays.binarySearch(days, end - current) >= 0) current++;
    return new Streaks(current, longest);
  }
}
