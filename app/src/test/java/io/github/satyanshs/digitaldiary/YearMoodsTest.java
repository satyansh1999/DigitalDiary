package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The calendar's moods and counts per day ({@link YearMoods}). */
public class YearMoodsTest {

  private static EntryMood entry(int month, int day, Integer mood) {
    EntryMood entry = new EntryMood();
    entry.month = month;
    entry.day = day;
    entry.mood = mood;
    return entry;
  }

  private static YearMoods year(int year, EntryMood... entries) {
    return YearMoods.ofYear(year, Arrays.asList(entries));
  }

  @Test
  public void aDayHasTheMoodOfItsLatestEntryWithOne() {
    YearMoods moods = year(2026, entry(11, 12, 2), entry(11, 12, 4), entry(11, 12, null));
    assertEquals(3, moods.entries(11, 12));
    assertEquals(4, moods.mood(11, 12));
  }

  @Test
  public void entriesWithoutMoodStillCount() {
    YearMoods moods = year(2026, entry(0, 1, null));
    assertEquals(1, moods.entries(0, 1));
    assertEquals(YearMoods.NONE, moods.mood(0, 1));
    assertEquals(1, moods.daysWritten(0));
    assertEquals(YearMoods.NONE, moods.usualMood(0));
  }

  @Test
  public void impossibleDatesAndMoodsAreIgnored() {
    YearMoods moods = year(2026, entry(1, 29, 3), entry(1, 31, 3), entry(12, 1, 3), entry(-1, 1, 3),
        entry(3, 0, 3), entry(3, 99, 3), entry(4, 5, 0), entry(4, 5, 6));
    assertEquals(0, moods.entries(1));
    assertEquals(0, moods.entries(3));
    assertEquals(2, moods.entries(4, 5));
    assertEquals(YearMoods.NONE, moods.mood(4, 5));
  }

  @Test
  public void leapDayCountsInALeapYear() {
    assertEquals(3, year(2028, entry(1, 29, 3)).mood(1, 29));
  }

  @Test
  public void countsDaysAndEntriesOfAMonth() {
    YearMoods moods = year(2026, entry(2, 1, 4), entry(2, 1, 4), entry(2, 31, null), entry(3, 1, 1));
    assertEquals(3, moods.entries(2));
    assertEquals(2, moods.daysWritten(2));
    assertEquals(1, moods.daysWritten(3));
    assertEquals(0, moods.daysWritten(4));
  }

  @Test
  public void usualMoodCountsDaysNotEntries() {
    YearMoods moods = year(2026, entry(2, 1, 1), entry(2, 1, 1), entry(2, 1, 1),
        entry(2, 2, 4), entry(2, 3, 4));
    assertEquals(4, moods.usualMood(2));
  }

  @Test
  public void usualMoodTakesTheBetterOneOfTwo() {
    assertEquals(5, year(2026, entry(2, 1, 5), entry(2, 2, 2)).usualMood(2));
    assertEquals(5, year(2026, entry(2, 1, 2), entry(2, 2, 5)).usualMood(2));
  }

  @Test
  public void ofMonthReadsPreviews() {
    List<EntryPreview> previews = new ArrayList<>();
    EntryPreview preview = new EntryPreview();
    preview.month = 11;
    preview.day = 25;
    preview.mood = 5;
    previews.add(preview);
    YearMoods moods = YearMoods.ofMonth(2026, previews);
    assertEquals(5, moods.mood(11, 25));
    assertEquals(0, YearMoods.ofMonth(2026, Collections.<EntryPreview>emptyList()).entries(11));
  }

  @Test
  public void usualMoodOfTheYear_countsTheDaysOfAllMonths() {
    assertEquals(YearMoods.NONE, year(2026, entry(0, 1, null)).usualMood());
    // February is mostly 5, but the year has more days with a 2.
    assertEquals(2, year(2026, entry(0, 1, 2), entry(1, 1, 5), entry(1, 2, 5), entry(2, 1, 2),
        entry(3, 1, 2)).usualMood());
    assertEquals(4, year(2026, entry(0, 1, 2), entry(1, 1, 4)).usualMood());
  }
}
