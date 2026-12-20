package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/**
 * On the device {@link DateLabels} uses the platform's locale patterns
 * ({@link AndroidDatePatterns}): US English puts the month first, British English the day, German
 * uses its own order and punctuation.
 */
@RunWith(AndroidJUnit4.class)
public class DateLabelsDeviceTest {

  @Test
  public void fullDateFollowsTheLocale() {
    assertEquals("Sunday, December 20, 2026", DateLabels.fullDate(2026, 11, 20, Locale.US));
    assertEquals("Sunday 20 December 2026", DateLabels.fullDate(2026, 11, 20, Locale.UK)
        .replace(",", ""));
    assertEquals("Sonntag, 20. Dezember 2026", DateLabels.fullDate(2026, 11, 20, Locale.GERMANY));
  }

  @Test
  public void shortDateAndMonthYear() {
    assertEquals("Dec 20, 2026", DateLabels.shortDate(2026, 11, 20, Locale.US));
    assertEquals("20 Dec 2026", DateLabels.shortDate(2026, 11, 20, Locale.UK));
    assertEquals("December 2026", DateLabels.monthYear(11, 2026, Locale.US));
    assertEquals("Dezember 2026", DateLabels.monthYear(11, 2026, Locale.GERMANY));
    assertTrue(DateLabels.weekdayDayMonth(2026, 2, 3, Locale.US).contains("March 3"));
  }
}
