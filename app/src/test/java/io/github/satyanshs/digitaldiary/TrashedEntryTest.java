package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** JVM tests for the days left that the trash shows ({@link TrashedEntry#daysLeft}). */
public class TrashedEntryTest {

  private static final long DELETED = 1_796_000_000_000L;
  private static final long DAY = 24L * 60 * 60 * 1000;

  @Test
  public void countsDownFromThirtyToOne() {
    assertEquals(30, TrashedEntry.daysLeft(DELETED, DELETED));
    assertEquals(30, TrashedEntry.daysLeft(DELETED, DELETED + DAY - 1));
    assertEquals(29, TrashedEntry.daysLeft(DELETED, DELETED + DAY));
    assertEquals(27, TrashedEntry.daysLeft(DELETED, DELETED + 3 * DAY));
    assertEquals(1, TrashedEntry.daysLeft(DELETED, DELETED + 30 * DAY - 1));
  }

  @Test
  public void neverShowsMoreThanThirtyOrLessThanZero() {
    assertEquals(0, TrashedEntry.daysLeft(DELETED, DELETED + 30 * DAY));
    assertEquals(0, TrashedEntry.daysLeft(DELETED, DELETED + 400 * DAY));
    assertEquals(30, TrashedEntry.daysLeft(DELETED, DELETED - 400 * DAY)); // clock set back
  }
}
