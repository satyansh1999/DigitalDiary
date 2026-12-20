package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Locale;

/** Local (JVM) tests for {@link DateLabels}, with a fixed locale. */
public class DateLabelsTest {

  private static final Locale EN = Locale.UK;

  @Test
  public void monthLabels() {
    assertEquals("March 2026", DateLabels.monthYear(2, 2026, EN));
    assertEquals("December 999", DateLabels.monthYear(11, 999, EN));
    assertEquals("March", DateLabels.monthName(2, EN));
    assertEquals("Mar", DateLabels.shortMonth(2, EN));
    assertEquals("MAR", DateLabels.monthBadge(2, EN));
    assertEquals("DEC", DateLabels.monthBadge(11, EN));
  }

  @Test
  public void dayLabels() {
    // 20 December 2026 is a Sunday.
    assertEquals("Sun", DateLabels.shortWeekday(2026, 11, 20, EN));
    assertEquals("Sunday, 20 December 2026", DateLabels.fullDate(2026, 11, 20, EN));
    assertEquals("Sun, 20 Dec 2026", DateLabels.mediumDate(2026, 11, 20, EN));
    assertEquals("20 Dec 2026", DateLabels.shortDate(2026, 11, 20, EN));
  }

  @Test
  public void monthNamesAreLocalised() {
    assertEquals("März 2026", DateLabels.monthYear(2, 2026, Locale.GERMANY));
  }

  @Test
  public void utcMillisRoundTrip() {
    assertEquals(0L, DateLabels.toUtcMillis(1970, 0, 1));
    // 2026-12-20T00:00:00Z
    assertEquals(1797724800000L, DateLabels.toUtcMillis(2026, 11, 20));
    assertArrayEquals(new int[]{2026, 11, 20}, DateLabels.fromUtcMillis(1797724800000L));
    // Leap day.
    assertArrayEquals(new int[]{2024, 1, 29}, DateLabels.fromUtcMillis(DateLabels.toUtcMillis(2024, 1, 29)));
  }

  @Test
  public void defaultEntryDate() {
    // Today is in the month: today.
    assertArrayEquals(new int[]{2026, 11, 20}, DateLabels.defaultEntryDate(2026, 11, 2026, 11, 20));
    // Another month (or year): the 1st of that month.
    assertArrayEquals(new int[]{2026, 2, 1}, DateLabels.defaultEntryDate(2026, 2, 2026, 11, 20));
    assertArrayEquals(new int[]{2025, 11, 1}, DateLabels.defaultEntryDate(2025, 11, 2026, 11, 20));
  }
}
