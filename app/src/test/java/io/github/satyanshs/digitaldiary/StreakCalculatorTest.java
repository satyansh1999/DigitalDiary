package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** JVM tests for {@link StreakCalculator}. */
public class StreakCalculatorTest {

  private static long d(int year, int month, int day) {
    return CalendarGrid.epochDay(year, month, day);
  }

  private static StreakCalculator.Streaks streaks(long today, long... days) {
    return StreakCalculator.compute(days, today);
  }

  private static final long TODAY = d(2026, 11, 20);

  @Test
  public void empty() {
    StreakCalculator.Streaks s = streaks(TODAY);
    assertEquals(0, s.current);
    assertEquals(0, s.longest);
  }

  @Test
  public void onlyToday() {
    StreakCalculator.Streaks s = streaks(TODAY, TODAY);
    assertEquals(1, s.current);
    assertEquals(1, s.longest);
  }

  @Test
  public void runEndingToday() {
    StreakCalculator.Streaks s = streaks(TODAY, TODAY - 2, TODAY, TODAY - 1);
    assertEquals(3, s.current);
    assertEquals(3, s.longest);
  }

  @Test
  public void runEndingYesterdayIsStillCurrent() {
    StreakCalculator.Streaks s = streaks(TODAY, TODAY - 1, TODAY - 2);
    assertEquals(2, s.current);
    assertEquals(2, s.longest);
  }

  @Test
  public void runEndingTwoDaysAgoIsBroken() {
    StreakCalculator.Streaks s = streaks(TODAY, TODAY - 2, TODAY - 3, TODAY - 4);
    assertEquals(0, s.current);
    assertEquals(3, s.longest);
  }

  @Test
  public void gapsSplitRuns() {
    // 5-day run long ago, 1-day gap, 2-day run ending today.
    StreakCalculator.Streaks s = streaks(TODAY,
        TODAY - 10, TODAY - 9, TODAY - 8, TODAY - 7, TODAY - 6, TODAY - 4, TODAY - 1, TODAY);
    assertEquals(2, s.current);
    assertEquals(5, s.longest);
  }

  @Test
  public void sameDayDuplicatesCountOnce() {
    StreakCalculator.Streaks s = streaks(TODAY, TODAY, TODAY, TODAY - 1, TODAY - 1, TODAY - 1);
    assertEquals(2, s.current);
    assertEquals(2, s.longest);
  }

  @Test
  public void leapDayIsPartOfARun() {
    long today = d(2024, 2, 1);
    StreakCalculator.Streaks s = streaks(today, d(2024, 1, 27), d(2024, 1, 28), d(2024, 1, 29), today);
    assertEquals(4, s.current);
    // Without the leap day the run breaks.
    s = streaks(today, d(2024, 1, 27), d(2024, 1, 28), today);
    assertEquals(1, s.current);
    assertEquals(2, s.longest);
    // In a non-leap year 28 February and 1 March are consecutive.
    s = streaks(d(2023, 2, 1), d(2023, 1, 28), d(2023, 2, 1));
    assertEquals(2, s.current);
  }

  @Test
  public void yearBoundary() {
    long today = d(2027, 0, 2);
    StreakCalculator.Streaks s = streaks(today, d(2026, 11, 30), d(2026, 11, 31), d(2027, 0, 1), today);
    assertEquals(4, s.current);
    assertEquals(4, s.longest);
  }

  @Test
  public void futureEntriesDoNotExtendCurrent() {
    StreakCalculator.Streaks s = streaks(TODAY, TODAY + 1, TODAY + 2);
    assertEquals(0, s.current);
    assertEquals(2, s.longest);
    s = streaks(TODAY, TODAY, TODAY + 1);
    assertEquals(1, s.current);
    assertEquals(2, s.longest);
  }

  @Test
  public void inputIsNotModified() {
    long[] days = {TODAY, TODAY - 5, TODAY - 1};
    StreakCalculator.compute(days, TODAY);
    assertEquals(TODAY, days[0]);
    assertEquals(TODAY - 5, days[1]);
  }
}
