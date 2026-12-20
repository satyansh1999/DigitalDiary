package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/** JVM tests for {@link DiaryStats}. */
public class DiaryStatsTest {

  private static EntryStat row(int year, int month, int day, int words, boolean fav, Integer mood) {
    EntryStat s = new EntryStat();
    s.year = year;
    s.month = month;
    s.day = day;
    s.wordCount = words;
    s.favorite = fav;
    s.mood = mood;
    return s;
  }

  @Test
  public void emptyDiary() {
    DiaryStats stats = DiaryStats.compute(Collections.<EntryStat>emptyList(), 2026, 11, 20);
    assertEquals(0, stats.totalEntries);
    assertEquals(0, stats.totalWords);
    assertEquals(0, stats.entriesThisYear);
    assertEquals(0, stats.favourites);
    assertEquals(0, stats.currentStreak);
    assertEquals(0, stats.longestStreak);
    assertEquals(0, stats.mostActiveWeekday);
    assertEquals(0, stats.maxMonthCount());
    assertEquals(0, stats.entriesWithMood);
  }

  @Test
  public void totalsAndBreakdowns() {
    List<EntryStat> rows = new ArrayList<>();
    rows.add(row(2025, 11, 31, 100, true, 5));   // Wednesday
    rows.add(row(2026, 0, 1, 50, false, null));   // Thursday
    rows.add(row(2026, 11, 19, 10, false, 3));    // Saturday
    rows.add(row(2026, 11, 20, 20, true, 3));     // Sunday (today)
    rows.add(row(2026, 11, 20, 5, false, null));  // Sunday, same day
    rows.add(row(2026, 1, 31, 7, false, null));   // impossible date: totals only
    DiaryStats stats = DiaryStats.compute(rows, 2026, 11, 20);

    assertEquals(6, stats.totalEntries);
    assertEquals(192, stats.totalWords);
    assertEquals(5, stats.entriesThisYear);
    assertEquals(2, stats.favourites);
    assertEquals(2, stats.currentStreak);
    assertEquals(2, stats.longestStreak);
    assertEquals(Calendar.SUNDAY, stats.mostActiveWeekday);
    assertEquals(2, stats.weekdayCounts[Calendar.SUNDAY - 1]);
    assertEquals(1, stats.weekdayCounts[Calendar.WEDNESDAY - 1]);
    assertArrayEquals(new int[]{1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 3}, stats.monthCounts);
    assertEquals(3, stats.maxMonthCount());
    assertArrayEquals(new int[]{0, 0, 2, 0, 1}, stats.moodCounts);
    assertEquals(3, stats.entriesWithMood);
    assertEquals(2026, stats.year);
  }

  @Test
  public void streakAcrossNewYear() {
    List<EntryStat> rows = new ArrayList<>();
    rows.add(row(2025, 11, 30, 1, false, null));
    rows.add(row(2025, 11, 31, 1, false, null));
    rows.add(row(2026, 0, 1, 1, false, null));
    DiaryStats stats = DiaryStats.compute(rows, 2026, 0, 2);
    assertEquals(3, stats.currentStreak);
    assertEquals(3, stats.longestStreak);
    assertEquals(1, stats.entriesThisYear);
  }

  @Test
  public void weekdayTieTakesEarliest() {
    List<EntryStat> rows = new ArrayList<>();
    rows.add(row(2026, 11, 21, 1, false, null)); // Monday
    rows.add(row(2026, 11, 22, 1, false, null)); // Tuesday
    assertEquals(Calendar.MONDAY, DiaryStats.compute(rows, 2026, 11, 22).mostActiveWeekday);
  }

  @Test
  public void ignoresOutOfRangeMoodAndNegativeWords() {
    List<EntryStat> rows = new ArrayList<>();
    rows.add(row(2026, 0, 5, -3, false, 9));
    DiaryStats stats = DiaryStats.compute(rows, 2026, 11, 20);
    assertEquals(0, stats.totalWords);
    assertEquals(0, stats.entriesWithMood);
  }
}
