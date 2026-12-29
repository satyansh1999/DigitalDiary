package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** JVM tests for {@link StatsPeriod} and {@link StatsStep}. */
public class StatsPeriodTest {

  /** A Wednesday. */
  private static final int TODAY = 20261230;

  private static StatsPeriod of(StatsPeriod.Kind kind, int day) {
    return StatsPeriod.of(kind, day, TODAY, Calendar.SUNDAY);
  }

  private static void assertDates(int from, int end, int to, StatsPeriod period) {
    assertEquals(from, period.from);
    assertEquals(end, period.end);
    assertEquals(to, period.to);
  }

  @Test
  public void theWeekStartsAsTheLocaleSays() {
    assertDates(20261227, 20270102, TODAY, of(StatsPeriod.Kind.WEEK, 0));
    assertDates(20261228, 20270103, TODAY,
        StatsPeriod.of(StatsPeriod.Kind.WEEK, 0, TODAY, Calendar.MONDAY));
    assertDates(20261226, 20270101, TODAY,
        StatsPeriod.of(StatsPeriod.Kind.WEEK, 0, TODAY, Calendar.SATURDAY));
    // On the first and on the last day of a week.
    assertEquals(20261220, of(StatsPeriod.Kind.WEEK, 20261220).from);
    assertEquals(20261220, of(StatsPeriod.Kind.WEEK, 20261226).from);
  }

  @Test
  public void calendarMonthsAndYears() {
    assertDates(20261201, 20261231, TODAY, of(StatsPeriod.Kind.MONTH, 0));
    assertDates(20240201, 20240231, 20240231, of(StatsPeriod.Kind.MONTH, 20240229));
    assertDates(20260101, 20261231, TODAY, of(StatsPeriod.Kind.YEAR, 0));
    assertDates(20250101, 20251231, 20251231, of(StatsPeriod.Kind.YEAR, 20250704));
  }

  @Test
  public void nothingAfterToday() {
    assertEquals(of(StatsPeriod.Kind.YEAR, 0), of(StatsPeriod.Kind.YEAR, 20300101));
    assertFalse(of(StatsPeriod.Kind.WEEK, 0).hasNext());
    assertFalse(of(StatsPeriod.Kind.MONTH, 0).hasNext());
    assertFalse(of(StatsPeriod.Kind.YEAR, 0).hasNext());
    assertEquals(of(StatsPeriod.Kind.YEAR, 0), of(StatsPeriod.Kind.YEAR, 0).step(1));
    assertDates(20261201, TODAY, TODAY,
        StatsPeriod.own(20261201, 20270301, TODAY, Calendar.SUNDAY));
  }

  @Test
  public void arrowsGoOverTheTurnOfTheYear() {
    StatsPeriod january = of(StatsPeriod.Kind.MONTH, 20260115);
    assertEquals(20251201, january.step(-1).from);
    assertEquals(january, january.step(-1).step(1));
    StatsPeriod week = of(StatsPeriod.Kind.WEEK, 20260101);
    assertDates(20251228, 20260103, 20260103, week);
    assertEquals(20251221, week.step(-1).from);
    assertEquals(20260104, week.step(1).from);
    assertEquals(20250101, of(StatsPeriod.Kind.YEAR, 0).step(-1).from);
    // Over a leap day.
    assertEquals(20240303, of(StatsPeriod.Kind.WEEK, 20240229).step(1).from);
  }

  @Test
  public void allAndOwnDatesHaveNoArrows() {
    StatsPeriod own = StatsPeriod.own(20260310, 20260301, TODAY, Calendar.SUNDAY);
    assertDates(20260301, 20260310, 20260310, own);
    for (StatsPeriod period : new StatsPeriod[]{own, of(StatsPeriod.Kind.ALL, 0)}) {
      assertFalse(period.hasSteps());
      assertFalse(period.hasNext());
      assertFalse(period.hasPrevious());
      assertFalse(period.isRunning());
      assertEquals(period, period.step(-1));
    }
  }

  @Test
  public void runningOnlyWhileTodayIsInside() {
    assertTrue(of(StatsPeriod.Kind.YEAR, 0).isRunning());
    assertFalse(of(StatsPeriod.Kind.YEAR, 20250101).isRunning());
    StatsPeriod lastDay = StatsPeriod.of(StatsPeriod.Kind.YEAR, 0, 20261231, Calendar.SUNDAY);
    assertTrue(lastDay.isRunning());
    assertFalse(lastDay.hasNext());
  }

  @Test
  public void ownDatesOfMoreThanAYearAreComparedAsWholeYears() {
    assertFalse(StatsPeriod.own(20250301, 20260228, TODAY, 1).comparesWholeYears());
    assertTrue(StatsPeriod.own(20250301, 20260301, TODAY, 1).comparesWholeYears());
  }

  // --- Steps -------------------------------------------------------------------------------------

  private static List<Integer> starts(List<StatsStep> steps) {
    List<Integer> starts = new ArrayList<>();
    for (StatsStep step : steps) starts.add(step.from);
    return starts;
  }

  @Test
  public void weeksAndMonthsHaveDays() {
    List<StatsStep> week = StatsStep.of(of(StatsPeriod.Kind.WEEK, 0), 20200101);
    assertEquals(7, week.size());
    assertEquals(20270102, week.get(6).from); // still to come, but part of the week
    assertEquals(29, StatsStep.of(of(StatsPeriod.Kind.MONTH, 20240201), 20200101).size());
    assertEquals(28, StatsStep.of(of(StatsPeriod.Kind.MONTH, 20250201), 20200101).size());
    assertEquals(StatsStep.Unit.DAY, week.get(0).unit);
  }

  @Test
  public void aYearHasTwelveMonths() {
    List<StatsStep> steps = StatsStep.of(of(StatsPeriod.Kind.YEAR, 0), 20200101);
    assertEquals(12, steps.size());
    assertEquals(20260201, steps.get(1).from);
    assertEquals(20260231, steps.get(1).to);
    assertEquals(1, StatsStep.indexOf(steps, 20260231));
    assertEquals(-1, StatsStep.indexOf(steps, 20270101));
  }

  @Test
  public void allHasYearsOrMonthsIfUnderTwoYears() {
    StatsPeriod all = of(StatsPeriod.Kind.ALL, 0);
    List<StatsStep> years = StatsStep.of(all, 20241230); // two years to the day
    assertEquals(StatsStep.Unit.YEAR, years.get(0).unit);
    assertEquals(java.util.Arrays.asList(20241230, 20250101, 20260101), starts(years));
    List<StatsStep> months = StatsStep.of(all, 20241231);
    assertEquals(StatsStep.Unit.MONTH, months.get(0).unit);
    assertEquals(25, months.size());
    assertEquals(20250101, months.get(1).from);
    assertEquals(TODAY, months.get(24).to);
  }

  @Test
  public void ownDatesHaveDaysThenMonthsThenYears() {
    List<StatsStep> days = StatsStep.of(StatsPeriod.own(20260115, 20260214, TODAY, 1), 20200101);
    assertEquals(31, days.size());
    assertEquals(20260201, days.get(17).from);
    List<StatsStep> months = StatsStep.of(StatsPeriod.own(20260115, 20260215, TODAY, 1), 20200101);
    assertEquals(java.util.Arrays.asList(20260115, 20260201), starts(months));
    assertEquals(20260215, months.get(1).to);
    assertEquals(StatsStep.Unit.MONTH,
        StatsStep.of(StatsPeriod.own(20240301, 20260228, TODAY, 1), 20200101).get(0).unit);
    assertEquals(StatsStep.Unit.YEAR,
        StatsStep.of(StatsPeriod.own(20240301, 20260301, TODAY, 1), 20200101).get(0).unit);
  }

  @Test
  public void mistypedYearsDontMakeEndlessCharts() {
    assertEquals(StatsStep.MAX_YEARS, StatsStep.of(of(StatsPeriod.Kind.ALL, 0), 10101).size());
  }
}
