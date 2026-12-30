package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/** JVM tests for {@link DiaryStats} and {@link DayRun}, with figures worked out by hand. */
public class DiaryStatsTest {

  /** A Wednesday. */
  private static final int TODAY = 20261230;

  private final List<EntryRow> mRows = new ArrayList<>();

  private EntryRow add(int date, String text, String... tags) {
    EntryRow row = TagsTest.row(date, "", text, tags);
    mRows.add(row);
    return row;
  }

  private void addDays(int from, int to) {
    for (long day = Days.toEpochDay(from); day <= Days.toEpochDay(to); day++) {
      add(Days.fromEpochDay(day), "one two");
    }
  }

  private DiaryStats stats(StatsPeriod period) {
    return DiaryStats.compute(mRows, period, Calendar.SUNDAY, Collections.<String>emptySet());
  }

  private DiaryStats stats(StatsPeriod.Kind kind, int day) {
    return stats(StatsPeriod.of(kind, day, TODAY, Calendar.SUNDAY));
  }

  private DiaryStats own(int from, int to) {
    return stats(StatsPeriod.own(from, to, TODAY, Calendar.SUNDAY));
  }

  private static String days(DayRun run) {
    return run.days() + " of " + run.wholeDays() + ": " + Days.fromEpochDay(run.from) + "-"
        + Days.fromEpochDay(run.to);
  }

  private static String years(DiaryStats stats) {
    StringBuilder out = new StringBuilder();
    for (DiaryStats.YearCount year : stats.years) {
      out.append(year.year).append('=').append(year.entries).append(year.selected ? "*" : "")
          .append(year.running ? "+" : "").append(' ');
    }
    return out.toString().trim();
  }

  @Test
  public void emptyDiary() {
    for (StatsPeriod.Kind kind : new StatsPeriod.Kind[]{StatsPeriod.Kind.WEEK, StatsPeriod.Kind.MONTH,
        StatsPeriod.Kind.YEAR, StatsPeriod.Kind.ALL}) {
      DiaryStats stats = stats(kind, 0);
      assertEquals(0, stats.entriesInAll);
      assertEquals(0, stats.entries);
      assertEquals(0, stats.words);
      assertEquals(0, stats.longestStreak.days());
      assertEquals(0, stats.currentStreak.days());
      assertNull(stats.silence);
      assertEquals(0, stats.mostActiveWeekday);
      assertTrue(stats.years.isEmpty());
      assertTrue(stats.tags.isEmpty());
    }
  }

  @Test
  public void totalsOfTheYear() {
    add(20251231, "a b c").favorite = true;
    add(20260101, "one two three four").favorite = true;
    add(20261229, "one").mood = 4;
    add(TODAY, "one two").mood = 4;
    add(TODAY, "").mood = 1;
    add(20261231, "tomorrow is not here yet").favorite = true;
    mRows.get(3).favorite = true;

    DiaryStats year = stats(StatsPeriod.Kind.YEAR, 0);
    assertEquals(4, year.entries);
    assertEquals(7, year.words);
    assertEquals(2, year.favourites);
    assertArrayEquals(new int[]{1, 0, 0, 2, 0}, year.moodCounts);
    assertEquals(3, year.entriesWithMood);
    assertEquals(20260101, year.from);
    assertEquals(TODAY, year.to);

    DiaryStats all = stats(StatsPeriod.Kind.ALL, 0);
    assertEquals(5, all.entries);
    assertEquals(5, all.entriesInAll);
    assertEquals(10, all.words);
    assertEquals(20251231, all.from);
    assertEquals("2025=1 2026=4+", years(all));
  }

  @Test
  public void impossibleDatesCountButHaveNoDay() {
    add(20260210, "one two");
    EntryRow impossible = add(20260231, "one two three four");
    impossible.mood = 9; // no such mood either
    impossible.title = null;
    DiaryStats month = stats(StatsPeriod.Kind.MONTH, 20260201);
    assertEquals(2, month.entries);
    assertEquals(6, month.words);
    assertEquals(0, month.entriesWithMood);
    assertEquals(1, month.longestStreak.days());
    assertEquals(1, month.weekdayCounts[Calendar.TUESDAY - 1]);
    assertEquals(1, Arrays.stream(month.weekdayCounts).sum());
    assertEquals(18, month.silence.days()); // 11 to 28 February
    int inSteps = 0;
    for (StatsStep step : month.steps) inSteps += step.entries;
    assertEquals(1, inSteps);
    // A month has the 31st, so the year has it in February.
    assertEquals(3, stats(StatsPeriod.Kind.YEAR, 0).steps.get(1).averageWords());
  }

  @Test
  public void onlyImpossibleDates() {
    add(20260231, "text");
    DiaryStats all = stats(StatsPeriod.Kind.ALL, 0);
    assertEquals(1, all.entries);
    assertNull(all.silence);
    assertEquals(0, all.longestStreak.days());
    assertEquals("2026=1+", years(all));
  }

  @Test
  public void anImpossibleFirstDateDoesNotCutTheStreakAfterIt() {
    add(20260231, "text");
    addDays(20260301, 20260305);
    assertEquals("5 of 5: 20260301-20260305", days(stats(StatsPeriod.Kind.ALL, 0).longestStreak));
  }

  @Test
  public void streaksAreCutAtTheEdges() {
    addDays(20251225, 20260105); // 12 days over the turn of the year
    addDays(20260310, 20260313);
    assertEquals("5 of 12: 20260101-20260105", days(stats(StatsPeriod.Kind.YEAR, 0).longestStreak));
    assertEquals("7 of 12: 20251225-20251231",
        days(stats(StatsPeriod.Kind.YEAR, 20250101).longestStreak));
    DayRun all = stats(StatsPeriod.Kind.ALL, 0).longestStreak;
    assertEquals(12, all.days());
    assertFalse(all.isCut());
    assertEquals(4, stats(StatsPeriod.Kind.MONTH, 20260301).longestStreak.days());
    assertEquals(0, stats(StatsPeriod.Kind.MONTH, 20260401).longestStreak.days());
  }

  @Test
  public void streakOverTheLeapDay() {
    addDays(20240227, 20240302);
    assertEquals("5 of 5: 20240227-20240302", days(stats(StatsPeriod.Kind.YEAR, 20240101).longestStreak));
    assertEquals("3 of 5: 20240227-20240229",
        days(stats(StatsPeriod.Kind.MONTH, 20240201).longestStreak));
  }

  @Test
  public void currentStreakIsAsOfTodayInEveryPeriod() {
    add(20250101, "old");
    addDays(20261227, 20261229); // nothing today yet
    assertEquals("3 of 3: 20261227-20261229",
        days(stats(StatsPeriod.Kind.YEAR, 20250101).currentStreak));
    add(TODAY, "today");
    assertEquals("4 of 4: 20261227-20261230", days(stats(StatsPeriod.Kind.WEEK, 0).currentStreak));
    add(20261231, "tomorrow");
    assertEquals(4, stats(StatsPeriod.Kind.ALL, 0).currentStreak.days());
  }

  @Test
  public void silenceIsCutAtTheEdgesAndKnowsTheRest() {
    EntryRow early = add(20260226, "early");
    EntryRow before = add(20260226, "before");
    EntryRow after = add(20260310, "after");
    add(20260310, "later that day");
    addDays(20260311, TODAY);
    // 27 February to 9 March: 2 + 9 days.
    DiaryStats year = stats(StatsPeriod.Kind.YEAR, 0);
    assertEquals("11 of 11: 20260227-20260309", days(year.silence));
    assertEquals(before.id, year.entryBeforeSilence);
    assertEquals(after.id, year.entryAfterSilence);
    assertFalse(before.id.equals(early.id));
    DiaryStats march = stats(StatsPeriod.Kind.MONTH, 20260301);
    assertEquals("9 of 11: 20260301-20260309", days(march.silence));
    assertTrue(march.silence.isCut());
    assertEquals(before.id, march.entryBeforeSilence); // outside March
    assertEquals("2 of 11: 20260227-20260228", days(stats(StatsPeriod.Kind.MONTH, 20260201).silence));
  }

  @Test
  public void silenceDoesNotBeginBeforeTheFirstEntryNorEndAfterToday() {
    add(20261228, "first");
    DiaryStats year = stats(StatsPeriod.Kind.YEAR, 0);
    assertEquals("2 of 2: 20261229-20261230", days(year.silence));
    assertNull(year.entryAfterSilence);
    assertNull(stats(StatsPeriod.Kind.YEAR, 20250101).silence);
    add(20261231, "tomorrow");
    assertEquals("2 of 2: 20261229-20261230", days(stats(StatsPeriod.Kind.YEAR, 0).silence));
  }

  @Test
  public void noDayMissed() {
    addDays(20261220, TODAY);
    DiaryStats week = stats(StatsPeriod.Kind.WEEK, 0);
    assertEquals(0, week.silence.days());
    assertNull(week.entryBeforeSilence);
  }

  @Test
  public void aPeriodWithoutEntriesIsAllSilence() {
    add(20260131, "a");
    add(20260401, "b");
    DiaryStats march = stats(StatsPeriod.Kind.MONTH, 20260301);
    assertEquals(0, march.entries);
    assertEquals("31 of 59: 20260301-20260331", days(march.silence)); // 28 + 31 days
    assertEquals(PeriodWords.Kind.TOO_FEW_ENTRIES, march.periodWords.kind);
    assertEquals(0, march.mostActiveWeekday);
  }

  @Test
  public void theMostActiveWeekdayIsTheFirstOfTheWeekOnATie() {
    add(20261220, "Sunday");
    add(20261221, "Monday");
    assertEquals(Calendar.SUNDAY, stats(StatsPeriod.Kind.YEAR, 0).mostActiveWeekday);
    StatsPeriod year = StatsPeriod.of(StatsPeriod.Kind.YEAR, 0, TODAY, Calendar.MONDAY);
    assertEquals(Calendar.MONDAY, DiaryStats.compute(mRows, year, Calendar.MONDAY,
        Collections.<String>emptySet()).mostActiveWeekday);
  }

  @Test
  public void averageLengthHasGapsNotZeros() {
    add(20260105, "one two three");
    add(20260120, "one two");
    add(20260301, "");
    DiaryStats year = stats(StatsPeriod.Kind.YEAR, 0);
    assertEquals(3, year.steps.get(0).averageWords()); // 5 words in 2 entries, rounded
    assertEquals(0, year.steps.get(1).entries); // a gap
    assertEquals(1, year.steps.get(2).entries); // written, but without words
    assertEquals(0, year.steps.get(2).averageWords());
  }

  @Test
  public void yearByYearForYearsAndAll() {
    add(20230704, "a");
    add(20230705, "a");
    add(20250101, "a");
    add(20251231, "a");
    assertEquals("2023=2 2024=0 2025=2* 2026=0+", years(stats(StatsPeriod.Kind.YEAR, 20250101)));
    assertEquals("2023=2 2024=0 2025=2 2026=0+", years(stats(StatsPeriod.Kind.ALL, 0)));
    // A year before the first entry is not in the list.
    assertEquals("2023=2 2024=0 2025=2 2026=0+", years(stats(StatsPeriod.Kind.YEAR, 20200101)));
  }

  @Test
  public void yearByYearForTheSameMonth() {
    add(20241205, "a");
    add(20251130, "a");
    add(20251201, "a");
    add(20251231, "a");
    add(20261224, "a");
    assertEquals("2024=1 2025=2 2026=1*+", years(stats(StatsPeriod.Kind.MONTH, 0)));
    // February of 2024 has the 29th, and an impossible 31st counts too.
    add(20240229, "a");
    add(20250231, "a");
    assertEquals("2024=1* 2025=1 2026=0", years(stats(StatsPeriod.Kind.MONTH, 20240201)));
  }

  @Test
  public void yearByYearForTheSameWeekOverTheTurnOfTheYear() {
    add(20240102, "a"); // belongs to 27 December 2023 to 2 January 2024
    add(20241227, "a");
    add(20250103, "a");
    add(20251231, "a");
    add(20260102, "a");
    add(20261227, "a");
    DiaryStats week = stats(StatsPeriod.Kind.WEEK, 0);
    assertEquals("2023=1 2024=1 2025=2 2026=1*+", years(week));
    assertEquals(20251227, week.years.get(2).from);
    assertEquals(20260102, week.years.get(2).to);
    assertEquals(TODAY, week.years.get(3).to);
  }

  @Test
  public void yearByYearLeavesOutDatesStillToCome() {
    add(20250115, "a");
    List<EntryRow> rows = mRows;
    int today = 20260110;
    StatsPeriod december = StatsPeriod.of(StatsPeriod.Kind.MONTH, 20251201, today, Calendar.SUNDAY);
    assertEquals("2025=0*", years(DiaryStats.compute(rows, december, Calendar.SUNDAY,
        Collections.<String>emptySet())));
  }

  @Test
  public void yearByYearForOwnDates() {
    add(20240229, "a");
    add(20240301, "a");
    add(20250228, "a");
    add(20250301, "a");
    // 29 February to 5 March: from 1 March in other years.
    DiaryStats leap = own(20240229, 20240305);
    assertEquals("2024=2* 2025=1 2026=0", years(leap));
    assertEquals(20250301, leap.years.get(1).from);
    // To 29 February: to the 28th in other years.
    DiaryStats toLeapDay = own(20240225, 20240229);
    assertEquals("2024=1* 2025=1 2026=0", years(toLeapDay));
    assertEquals(20250228, toLeapDay.years.get(1).to);
    // Longer than a year: whole years, each of them highlighted.
    assertEquals("2024=2* 2025=2* 2026=0+", years(own(20240101, 20250601)));
    // Own dates that end today are complete.
    assertEquals("2024=0 2025=0 2026=0*", years(own(20261201, TODAY)));
  }

  @Test
  public void tagsOfThePeriodOverTime() {
    add(20250101, "", "Old");
    add(20260105, "a day by the #sea", "Travel");
    add(20260106, "#travel and #travel", "Family");
    add(20260310, "", "travel");
    DiaryStats year = stats(StatsPeriod.Kind.YEAR, 0);
    assertEquals(3, year.tags.size());
    assertEquals("travel", Tags.key(year.tags.get(0).tag));
    assertEquals(3, year.tags.get(0).entries);
    assertArrayEquals(new int[]{2, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0}, year.tags.get(0).perStep);
    // Of equal ones the last used comes first.
    assertEquals("Family", year.tags.get(1).tag);
    assertEquals("sea", year.tags.get(2).tag);
  }

  @Test
  public void aLargeDiaryIsQuick() {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 300; i++) text.append("word").append(i % 150).append(' ');
    for (int i = 0; i < 5000; i++) add(Days.fromEpochDay(Days.toEpochDay(TODAY) - i), text.toString());
    long start = System.nanoTime();
    DiaryStats stats = stats(StatsPeriod.Kind.ALL, 0);
    assertEquals(1_500_000, stats.words);
    assertTrue((System.nanoTime() - start) / 1_000_000_000 < 10);
  }
}
