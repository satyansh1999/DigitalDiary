package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/** JVM tests for {@link CalendarGrid}. */
public class CalendarGridTest {

  @Test
  public void decemberStartingTuesday_sundayFirst() {
    // 1 December 2026 is a Tuesday.
    CalendarGrid grid = CalendarGrid.of(2026, 11, Calendar.SUNDAY);
    assertEquals(2, grid.leadingBlanks);
    assertEquals(31, grid.daysInMonth);
    assertEquals(5, grid.rows);
    assertEquals(35, grid.cellCount());
    assertEquals(0, grid.dayAt(0));
    assertEquals(0, grid.dayAt(1));
    assertEquals(1, grid.dayAt(2));
    assertEquals(31, grid.dayAt(32));
    assertEquals(0, grid.dayAt(33));
    assertEquals(2, grid.cellOf(1));
    assertEquals(21, grid.cellOf(20));
  }

  @Test
  public void decemberStartingTuesday_mondayFirst() {
    CalendarGrid grid = CalendarGrid.of(2026, 11, Calendar.MONDAY);
    assertEquals(1, grid.leadingBlanks);
    assertEquals(5, grid.rows);
    assertArrayEquals(new int[]{Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
        Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY}, grid.weekdayOrder());
  }

  @Test
  public void saturdayFirst() {
    // Middle East locales start on Saturday. 1 December 2026 (Tuesday) is the 4th column.
    CalendarGrid grid = CalendarGrid.of(2026, 11, Calendar.SATURDAY);
    assertEquals(3, grid.leadingBlanks);
    assertArrayEquals(new int[]{7, 1, 2, 3, 4, 5, 6}, grid.weekdayOrder());
  }

  @Test
  public void monthStartingOnFirstColumnHasNoBlanks() {
    // 1 February 2026 is a Sunday: 28 days fill exactly four rows.
    CalendarGrid grid = CalendarGrid.of(2026, 1, Calendar.SUNDAY);
    assertEquals(0, grid.leadingBlanks);
    assertEquals(28, grid.daysInMonth);
    assertEquals(4, grid.rows);
  }

  @Test
  public void sixRows() {
    // 1 August 2026 is a Saturday; 31 days with 6 blanks need six rows (Sunday first).
    CalendarGrid grid = CalendarGrid.of(2026, 7, Calendar.SUNDAY);
    assertEquals(6, grid.leadingBlanks);
    assertEquals(6, grid.rows);
    // Monday first: 5 blanks, still 6 rows.
    assertEquals(6, CalendarGrid.of(2026, 7, Calendar.MONDAY).rows);
  }

  @Test
  public void leapYears() {
    assertEquals(29, CalendarGrid.of(2024, 1, Calendar.SUNDAY).daysInMonth);
    assertEquals(28, CalendarGrid.of(2025, 1, Calendar.SUNDAY).daysInMonth);
    assertEquals(28, CalendarGrid.of(1900, 1, Calendar.SUNDAY).daysInMonth);
    assertEquals(29, CalendarGrid.of(2000, 1, Calendar.SUNDAY).daysInMonth);
    assertTrue(CalendarGrid.isValidDate(2024, 1, 29));
    assertFalse(CalendarGrid.isValidDate(2023, 1, 29));
    assertFalse(CalendarGrid.isValidDate(2026, 3, 31));
    assertFalse(CalendarGrid.isValidDate(2026, 12, 1));
    assertFalse(CalendarGrid.isValidDate(2026, 0, 0));
  }

  @Test
  public void everyMonthAndFirstDayMatchesJavaCalendar() {
    for (int year = 1999; year <= 2030; year++) {
      for (int month = 0; month < 12; month++) {
        GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(year, month, 1);
        int firstWeekday = c.get(Calendar.DAY_OF_WEEK);
        for (int first = Calendar.SUNDAY; first <= Calendar.SATURDAY; first++) {
          CalendarGrid grid = CalendarGrid.of(year, month, first);
          assertEquals(c.getActualMaximum(Calendar.DAY_OF_MONTH), grid.daysInMonth);
          // The 1st sits in the column of its weekday.
          assertEquals(firstWeekday, grid.weekdayOrder()[grid.cellOf(1) % 7]);
          assertTrue(grid.leadingBlanks < 7);
          assertTrue(grid.cellCount() - grid.leadingBlanks - grid.daysInMonth < 7);
        }
      }
    }
  }

  @Test
  public void epochDayAndWeekday() {
    assertEquals(0, CalendarGrid.epochDay(1970, 0, 1));
    assertEquals(Calendar.THURSDAY, CalendarGrid.dayOfWeek(0));
    assertEquals(-1, CalendarGrid.epochDay(1969, 11, 31));
    assertEquals(Calendar.WEDNESDAY, CalendarGrid.dayOfWeek(-1));
    // 2026-12-20 = 1797724800000 ms / 86400000.
    assertEquals(20807, CalendarGrid.epochDay(2026, 11, 20));
    assertEquals(Calendar.SUNDAY, CalendarGrid.dayOfWeek(20807));
    // Across a leap day.
    assertEquals(2, CalendarGrid.epochDay(2024, 2, 1) - CalendarGrid.epochDay(2024, 1, 28));
    assertEquals(1, CalendarGrid.epochDay(2023, 2, 1) - CalendarGrid.epochDay(2023, 1, 28));
  }

  @Test(expected = IllegalArgumentException.class)
  public void rejectsBadMonth() {
    CalendarGrid.of(2026, 12, Calendar.SUNDAY);
  }

  @Test(expected = IllegalArgumentException.class)
  public void rejectsBadFirstDay() {
    CalendarGrid.of(2026, 0, 0);
  }
}
