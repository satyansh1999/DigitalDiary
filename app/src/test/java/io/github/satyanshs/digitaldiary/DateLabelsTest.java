package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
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
  public void weekdayNamesAndDayMonth() {
    assertEquals("Sun", DateLabels.shortWeekdayName(Calendar.SUNDAY, EN));
    assertEquals("Tue", DateLabels.shortWeekdayName(Calendar.TUESDAY, EN));
    assertEquals("Saturday", DateLabels.weekdayName(Calendar.SATURDAY, EN));
    assertEquals("20 December", DateLabels.dayMonth(2026, 11, 20, EN));
    assertEquals("Tuesday 3 March", DateLabels.weekdayDayMonth(2026, 2, 3, EN));
  }

  @After
  public void resetPatterns() {
    DateLabels.resetPatternSource();
  }

  @Test
  public void combinedLabelsUseThePatternSource() {
    List<String> skeletons = new ArrayList<>();
    // A US-style source: month before day.
    DateLabels.setPatternSource((skeleton, locale) -> {
      skeletons.add(skeleton);
      switch (skeleton) {
        case "EEEEdMMMMy": return "EEEE, MMMM d, y";
        case "dMMMy": return "MMM d, y";
        case "MMMMy": return "MMMM y";
        default: return DateLabels.FIXED.bestPattern(skeleton, locale);
      }
    });
    assertEquals("Sunday, December 20, 2026", DateLabels.fullDate(2026, 11, 20, Locale.US));
    assertEquals("Dec 20, 2026", DateLabels.shortDate(2026, 11, 20, Locale.US));
    assertEquals("March 2026", DateLabels.monthYear(2, 2026, Locale.US));
    assertEquals("EEEEdMMMMy", skeletons.get(0));
    // Single fields don't ask.
    int asked = skeletons.size();
    DateLabels.monthName(2, Locale.US);
    DateLabels.shortWeekday(2026, 11, 20, Locale.US);
    assertEquals(asked, skeletons.size());
  }

  @Test
  public void badPatternFallsBackToFixed() {
    DateLabels.setPatternSource((skeleton, locale) -> "not a pattern q");
    assertEquals("20 Dec 2026", DateLabels.shortDate(2026, 11, 20, EN));
  }

  @Test
  public void jvmUsesFixedPatterns() {
    DateLabels.resetPatternSource();
    assertEquals("Sunday, 20 December 2026", DateLabels.fullDate(2026, 11, 20, Locale.US));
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
