package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

/** JVM tests for the daily writing reminder's time arithmetic ({@link WritingReminder}). */
public class WritingReminderTest {

  private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
  private static final TimeZone NEW_YORK = TimeZone.getTimeZone("America/New_York");

  private static long at(TimeZone zone, int year, int month0, int day, int hour, int minute) {
    Calendar c = Calendar.getInstance(zone);
    c.clear();
    c.set(year, month0, day, hour, minute, 0);
    return c.getTimeInMillis();
  }

  private static String local(TimeZone zone, long millis) {
    Calendar c = Calendar.getInstance(zone);
    c.setTimeInMillis(millis);
    return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d %02d:%02d",
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
  }

  @Test
  public void laterToday_firesToday() {
    long now = at(UTC, 2026, Calendar.DECEMBER, 20, 18, 30);
    assertEquals(at(UTC, 2026, Calendar.DECEMBER, 20, 21, 0),
        WritingReminder.nextTriggerAt(now, 21 * 60, UTC));
  }

  @Test
  public void alreadyPassed_firesTomorrow() {
    long now = at(UTC, 2026, Calendar.DECEMBER, 20, 21, 30);
    assertEquals(at(UTC, 2026, Calendar.DECEMBER, 21, 21, 0),
        WritingReminder.nextTriggerAt(now, 21 * 60, UTC));
  }

  @Test
  public void exactlyNow_firesTomorrow() {
    // The receiver reschedules at the moment it fires: it must not fire again straight away.
    long now = at(UTC, 2026, Calendar.DECEMBER, 20, 21, 0);
    assertEquals(at(UTC, 2026, Calendar.DECEMBER, 21, 21, 0),
        WritingReminder.nextTriggerAt(now, 21 * 60, UTC));
  }

  @Test
  public void endOfYear_rollsIntoNextYear() {
    long now = at(UTC, 2026, Calendar.DECEMBER, 31, 23, 0);
    assertEquals(at(UTC, 2027, Calendar.JANUARY, 1, 7, 15),
        WritingReminder.nextTriggerAt(now, 7 * 60 + 15, UTC));
  }

  @Test
  public void midnight_isValid() {
    long now = at(UTC, 2026, Calendar.DECEMBER, 20, 12, 0);
    assertEquals(at(UTC, 2026, Calendar.DECEMBER, 21, 0, 0),
        WritingReminder.nextTriggerAt(now, 0, UTC));
  }

  @Test
  public void keepsWallClockTimeAcrossClocksGoingForward() {
    // US clocks went forward on 8 March 2026 at 02:00.
    long now = at(NEW_YORK, 2026, Calendar.MARCH, 7, 22, 0);
    assertEquals("2026-03-08 21:00",
        local(NEW_YORK, WritingReminder.nextTriggerAt(now, 21 * 60, NEW_YORK)));
  }

  @Test
  public void keepsWallClockTimeAcrossClocksGoingBack() {
    // US clocks went back on 1 November 2026 at 02:00.
    long now = at(NEW_YORK, 2026, Calendar.OCTOBER, 31, 22, 0);
    assertEquals("2026-11-01 21:00",
        local(NEW_YORK, WritingReminder.nextTriggerAt(now, 21 * 60, NEW_YORK)));
  }

  @Test
  public void timeSkippedByClocksGoingForward_firesJustAfterTheJump() {
    // 02:30 does not exist on 8 March 2026 in New York; it is normalised to 03:30 that day.
    long now = at(NEW_YORK, 2026, Calendar.MARCH, 7, 22, 0);
    assertEquals("2026-03-08 03:30",
        local(NEW_YORK, WritingReminder.nextTriggerAt(now, 2 * 60 + 30, NEW_YORK)));
  }

  @Test
  public void invalidMinuteOfDay_usesDefault() {
    long now = at(UTC, 2026, Calendar.DECEMBER, 20, 8, 0);
    long expected = at(UTC, 2026, Calendar.DECEMBER, 20, 21, 0);
    assertEquals(expected, WritingReminder.nextTriggerAt(now, -5, UTC));
    assertEquals(expected, WritingReminder.nextTriggerAt(now, 24 * 60, UTC));
  }

  @Test
  public void minuteOfDayFrom_toleratesStoredTypes() {
    assertEquals(450, WritingReminder.minuteOfDayFrom(450));
    assertEquals(450, WritingReminder.minuteOfDayFrom(450L));
    assertEquals(450, WritingReminder.minuteOfDayFrom(" 450 "));
    assertEquals(WritingReminder.DEFAULT_MINUTE_OF_DAY, WritingReminder.minuteOfDayFrom(null));
    assertEquals(WritingReminder.DEFAULT_MINUTE_OF_DAY, WritingReminder.minuteOfDayFrom("nine"));
    assertEquals(WritingReminder.DEFAULT_MINUTE_OF_DAY, WritingReminder.minuteOfDayFrom(1440));
    assertEquals(WritingReminder.DEFAULT_MINUTE_OF_DAY, WritingReminder.minuteOfDayFrom(true));
  }
}
