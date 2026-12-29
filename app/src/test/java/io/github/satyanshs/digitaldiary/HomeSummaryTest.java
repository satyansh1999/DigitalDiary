package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** JVM tests for {@link HomeSummary}. */
public class HomeSummaryTest {
  private static final int TODAY = Days.number(2026, 11, 20);

  private static EntryStat row(int year, int month, int day) {
    EntryStat s = new EntryStat();
    s.year = year;
    s.month = month;
    s.day = day;
    return s;
  }

  @Test
  public void emptyDiary() {
    HomeSummary summary = HomeSummary.of(Collections.emptyList(), TODAY);
    assertEquals(0, summary.entries);
    assertEquals(0, summary.daysThisMonth);
    assertEquals(0, summary.streak);
    assertEquals(0, summary.onThisDay);
    assertEquals(0, summary.thisWeek);
  }

  @Test
  public void countsDaysNotEntries() {
    HomeSummary summary = HomeSummary.of(Arrays.asList(
        row(2026, 11, 1), row(2026, 11, 19), row(2026, 11, 20), row(2026, 11, 20),
        row(2026, 10, 20), row(2025, 11, 20), row(2025, 11, 18), row(2024, 11, 23)), TODAY);
    assertEquals(8, summary.entries);
    assertEquals(3, summary.daysThisMonth);
    assertEquals(2, summary.streak);
    assertEquals(1, summary.onThisDay);
    assertEquals(2, summary.thisWeek);
  }

  @Test
  public void impossibleDatesCountAsEntriesOnly() {
    int today = Days.number(2026, 1, 28);
    HomeSummary summary = HomeSummary.of(
        Arrays.asList(row(2026, 1, 31), row(2025, 1, 31), row(2025, 1, 30)), today);
    assertEquals(3, summary.entries);
    assertEquals(0, summary.daysThisMonth);
    assertEquals(0, summary.streak);
    assertEquals(0, summary.onThisDay);
    assertEquals(0, summary.thisWeek);
  }
}
