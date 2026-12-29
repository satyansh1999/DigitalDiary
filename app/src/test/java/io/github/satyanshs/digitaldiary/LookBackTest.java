package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** JVM tests for {@link LookBack}. Dates are yyyymmdd with 0-based months, see {@link Days}. */
public class LookBackTest {

  private static int part(int today, int year, int month, int day) {
    return new LookBack(today).partOf(Days.number(year, month, day));
  }

  @Test
  public void sameDayAndSameWeekOfEarlierYears() {
    int today = Days.number(2026, 5, 15);
    assertEquals(LookBack.THIS_DAY, part(today, 2025, 5, 15));
    assertEquals(LookBack.THIS_DAY, part(today, 2010, 5, 15));
    assertEquals(LookBack.THIS_WEEK, part(today, 2025, 5, 12));
    assertEquals(LookBack.THIS_WEEK, part(today, 2010, 5, 18));
    assertEquals(LookBack.NONE, part(today, 2025, 5, 11));
    assertEquals(LookBack.NONE, part(today, 2025, 5, 19));
    assertEquals(LookBack.NONE, part(today, 2025, 4, 15));
  }

  @Test
  public void thisYearAndLaterYearsAreNotLookedBackOn() {
    int today = Days.number(2026, 5, 15);
    assertEquals(LookBack.NONE, part(today, 2026, 5, 15));
    assertEquals(LookBack.NONE, part(today, 2026, 5, 13));
    assertEquals(LookBack.NONE, part(today, 2027, 5, 15));
  }

  @Test
  public void weekAcrossNewYear() {
    int newYear = Days.number(2027, 0, 1);
    assertEquals(LookBack.THIS_DAY, part(newYear, 2026, 0, 1));
    assertEquals(LookBack.THIS_WEEK, part(newYear, 2026, 0, 4));
    assertEquals(LookBack.THIS_WEEK, part(newYear, 2025, 11, 29));
    assertEquals(LookBack.NONE, part(newYear, 2025, 11, 28));
    assertEquals("three days ago, not a year ago", LookBack.NONE, part(newYear, 2026, 11, 29));

    int december = Days.number(2026, 11, 30);
    assertEquals(LookBack.THIS_WEEK, part(december, 2026, 0, 2));
    assertEquals(LookBack.THIS_WEEK, part(december, 2025, 11, 31));
    assertEquals(LookBack.NONE, part(december, 2026, 0, 3));
  }

  @Test
  public void leapDayInAYearWithoutIt() {
    assertEquals(LookBack.THIS_DAY, part(Days.number(2027, 1, 28), 2024, 1, 29));
    assertEquals(LookBack.THIS_DAY, part(Days.number(2027, 1, 28), 2024, 1, 28));
    assertEquals(LookBack.THIS_WEEK, part(Days.number(2027, 2, 1), 2024, 1, 29));
    assertEquals(LookBack.NONE, part(Days.number(2027, 2, 4), 2024, 1, 29));
  }

  @Test
  public void leapDayInALeapYear() {
    int leapDay = Days.number(2028, 1, 29);
    assertEquals(LookBack.THIS_DAY, part(leapDay, 2024, 1, 29));
    assertEquals(LookBack.THIS_DAY, part(leapDay, 2027, 1, 28));
    assertEquals(LookBack.THIS_WEEK, part(leapDay, 2024, 1, 28));
    assertEquals(LookBack.THIS_WEEK, part(Days.number(2028, 1, 28), 2024, 1, 29));
  }

  @Test
  public void impossibleDatesAreLeftOut() {
    assertEquals(LookBack.NONE, part(Days.number(2026, 1, 28), 2025, 1, 31));
    assertEquals(LookBack.NONE, part(Days.number(2026, 2, 1), 2025, 1, 29));
  }

  private static List<UUID> ids(int count) {
    List<UUID> ids = new ArrayList<>();
    for (int i = 0; i < count; i++) ids.add(new UUID(0, i));
    return ids;
  }

  @Test
  public void randomAvoidsTheLastTen() {
    List<UUID> all = ids(13);
    List<UUID> recent = all.subList(0, 10);
    Set<UUID> seen = new HashSet<>();
    Random random = new Random(1);
    for (int i = 0; i < 200; i++) seen.add(LookBack.random(all, recent, random));
    assertEquals(new HashSet<>(all.subList(10, 13)), seen);
  }

  @Test
  public void smallDiaryNeverRepeatsAtOnce() {
    List<UUID> all = ids(3);
    List<UUID> recent = new ArrayList<>();
    Random random = new Random(1);
    UUID last = null;
    for (int i = 0; i < 50; i++) {
      UUID next = LookBack.random(all, recent, random);
      assertTrue(all.contains(next));
      assertNotEquals(last, next);
      recent = LookBack.remember(recent, next);
      last = next;
    }
  }

  @Test
  public void oneEntryAndNone() {
    List<UUID> one = ids(1);
    assertEquals(one.get(0), LookBack.random(one, one, new Random(1)));
    assertNull(LookBack.random(Collections.emptyList(), one, new Random(1)));
  }

  @Test
  public void deletedEntriesInTheHistoryDontMatter() {
    List<UUID> two = ids(2);
    List<UUID> recent = Arrays.asList(two.get(0), new UUID(9, 9));
    assertEquals(two.get(1), LookBack.random(two, recent, new Random(1)));
  }

  @Test
  public void remembersTheLastTenWithoutRepeats() {
    List<UUID> ids = ids(12);
    List<UUID> recent = new ArrayList<>();
    for (UUID id : ids) recent = LookBack.remember(recent, id);
    assertEquals(ids.subList(2, 12), recent);

    recent = LookBack.remember(recent, ids.get(5));
    assertEquals(10, recent.size());
    assertEquals(ids.get(5), recent.get(9));
    assertEquals(5, recent.indexOf(ids.get(8)));
  }
}
