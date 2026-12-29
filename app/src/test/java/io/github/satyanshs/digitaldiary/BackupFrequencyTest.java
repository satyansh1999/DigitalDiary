package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/** JVM tests for {@link BackupFrequency}: when an automatic backup is due. */
public class BackupFrequencyTest {

  private static final TimeZone INDIA = TimeZone.getTimeZone("Asia/Kolkata");

  /** @param month 1 to 12 */
  private static long at(int year, int month, int day, int hour, int minute) {
    Calendar calendar = new GregorianCalendar(INDIA);
    calendar.clear();
    calendar.set(year, month - 1, day, hour, minute);
    return calendar.getTimeInMillis();
  }

  private static boolean due(BackupFrequency frequency, long last, long now) {
    return frequency.isDue(last, now, INDIA);
  }

  @Test
  public void withoutABackup_isAlwaysDue() {
    for (BackupFrequency frequency : BackupFrequency.values()) {
      assertTrue(due(frequency, 0, at(2026, 12, 3, 9, 0)));
    }
  }

  @Test
  public void daily_isDueOnTheNextDate_evenAFewMinutesLater() {
    long last = at(2026, 12, 3, 23, 50);
    assertFalse(due(BackupFrequency.DAILY, last, last));
    assertFalse(due(BackupFrequency.DAILY, last, at(2026, 12, 3, 23, 59)));
    assertTrue(due(BackupFrequency.DAILY, last, at(2026, 12, 4, 0, 5)));
  }

  @Test
  public void daily_isNotDueTwiceOnOneDate() {
    assertFalse(due(BackupFrequency.DAILY, at(2026, 12, 3, 0, 1), at(2026, 12, 3, 23, 59)));
  }

  @Test
  public void weekly_isDueAfterSevenDates() {
    long last = at(2026, 12, 28, 18, 0);
    assertFalse(due(BackupFrequency.WEEKLY, last, at(2027, 1, 3, 23, 59)));
    assertTrue(due(BackupFrequency.WEEKLY, last, at(2027, 1, 4, 0, 0)));
    assertTrue(due(BackupFrequency.WEEKLY, last, at(2028, 1, 1, 0, 0)));
  }

  @Test
  public void monthly_isDueOnTheSameDayOfTheNextMonth() {
    long last = at(2026, 12, 15, 12, 0);
    assertFalse(due(BackupFrequency.MONTHLY, last, at(2027, 1, 14, 23, 59)));
    assertTrue(due(BackupFrequency.MONTHLY, last, at(2027, 1, 15, 0, 0)));
  }

  @Test
  public void monthly_fromTheEndOfALongMonth_isDueOnTheLastDayOfTheShortOne() {
    long last = at(2027, 1, 31, 12, 0);
    assertFalse(due(BackupFrequency.MONTHLY, last, at(2027, 2, 27, 23, 59)));
    assertTrue(due(BackupFrequency.MONTHLY, last, at(2027, 2, 28, 0, 0)));
  }

  @Test
  public void aBackupInTheFuture_isDue_soThatAClockSetBackDoesNotStopBackups() {
    long last = at(2030, 1, 1, 12, 0);
    for (BackupFrequency frequency : BackupFrequency.values()) {
      assertTrue(due(frequency, last, at(2026, 12, 3, 9, 0)));
    }
    // An hour back on the same date is no reason.
    assertFalse(due(BackupFrequency.DAILY, at(2026, 12, 3, 10, 0), at(2026, 12, 3, 9, 0)));
  }

  @Test
  public void changeToSummerTime_doesNotMoveTheDate() {
    TimeZone berlin = TimeZone.getTimeZone("Europe/Berlin");
    Calendar calendar = new GregorianCalendar(berlin);
    calendar.clear();
    calendar.set(2027, Calendar.MARCH, 27, 23, 30);
    long last = calendar.getTimeInMillis();
    calendar.clear();
    calendar.set(2027, Calendar.APRIL, 3, 0, 10);
    assertTrue(BackupFrequency.WEEKLY.isDue(last, calendar.getTimeInMillis(), berlin));
  }

  @Test
  public void unknownKey_isWeekly_andTheKeysStay() {
    assertEquals(BackupFrequency.WEEKLY, BackupFrequency.fromKey(null));
    assertEquals(BackupFrequency.WEEKLY, BackupFrequency.fromKey("hourly"));
    assertEquals(BackupFrequency.DAILY, BackupFrequency.fromKey("daily"));
    assertEquals(BackupFrequency.WEEKLY, BackupFrequency.fromKey("weekly"));
    assertEquals(BackupFrequency.MONTHLY, BackupFrequency.fromKey("monthly"));
  }
}
