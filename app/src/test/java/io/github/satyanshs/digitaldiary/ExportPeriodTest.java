package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** JVM tests for {@link ExportPeriod}: the dates of a saved file and what they are called. */
public class ExportPeriodTest {

  private static final int NOVEMBER = 20261101;
  private static final UUID FOLDER = new UUID(1, 1);
  private static final SearchFilter IN_FOLDER = SearchFilter.NONE.withFolder(FOLDER);
  private static final SearchFilter TRAVEL = SearchFilter.NONE.withTags(
      Collections.singletonList("travel"), SearchFilter.TagMode.ANY);

  private static final SearchChips.Texts TEXTS = new SearchChips.Texts() {
    @Override
    public String get(int text, Object... values) {
      if (text == R.string.search_dates_between) return values[0] + " – " + values[1];
      if (text == R.string.export_search_and_dates) return values[0] + ", " + values[1];
      return "text" + Arrays.toString(values);
    }

    @Override
    public String count(int text, int count) {
      return count + " things";
    }
  };

  private static EntryRow row(int date) {
    EntryRow row = new EntryRow();
    row.id = UUID.randomUUID();
    row.year = Days.year(date);
    row.month = Days.month(date);
    row.day = Days.day(date);
    row.text = "x";
    return row;
  }

  private static void assertDates(int from, int to, ExportPeriod.Shortcut shortcut, int today) {
    SearchFilter chosen = ExportPeriod.choose(shortcut, SearchFilter.NONE, today);
    ExportPeriod.Range range = ExportPeriod.range(chosen, 0, Collections.emptyList());
    assertEquals(from, range.from);
    assertEquals(to, range.to);
    assertTrue(ExportPeriod.isChosen(shortcut, chosen, today));
  }

  @Test
  public void shortcuts_areWholeMonths() {
    assertDates(20261201, 20261231, ExportPeriod.Shortcut.THIS_MONTH, 20261230);
    assertDates(20261001, 20261231, ExportPeriod.Shortcut.LAST_3_MONTHS, 20261230);
    assertDates(20260101, 20261231, ExportPeriod.Shortcut.THIS_YEAR, 20261230);
    assertDates(20251101, 20260131, ExportPeriod.Shortcut.LAST_3_MONTHS, 20260131);
    assertDates(20251201, 20260228, ExportPeriod.Shortcut.LAST_3_MONTHS, 20260228);
    assertDates(20260101, 20260331, ExportPeriod.Shortcut.LAST_3_MONTHS, 20260301);
    assertDates(20240201, 20240229, ExportPeriod.Shortcut.THIS_MONTH, 20240229);
  }

  @Test
  public void shortcuts_leaveTheMonthButKeepTheSearch() {
    for (ExportPeriod.Shortcut shortcut : ExportPeriod.Shortcut.values()) {
      assertNull(ExportPeriod.choose(shortcut, IN_FOLDER, 20261230).folder);
      assertEquals(TRAVEL.tags, ExportPeriod.choose(shortcut, TRAVEL, 20261230).tags);
      assertFalse(ExportPeriod.isChosen(shortcut, IN_FOLDER, 20261130));
    }
    assertEquals(TRAVEL, ExportPeriod.choose(ExportPeriod.Shortcut.ALL, TRAVEL.withYear(2026), 20261230));
  }

  @Test
  public void ownDates_includeBothEnds_andLeaveTheMonth() {
    List<EntryRow> all = Arrays.asList(row(20260930), row(20261001), row(20261002));
    assertEquals(all.subList(0, 2), ExportText.select(all, null,
        ExportPeriod.own(IN_FOLDER, 20260930, 20261001)));
    assertEquals(all.subList(1, 2), ExportText.select(all, null,
        ExportPeriod.own(IN_FOLDER, 20261001, 20261001)));
  }

  @Test
  public void ownDates_toTheEndOfAMonth_haveItsImpossibleDates() {
    List<EntryRow> all = Arrays.asList(row(20230228), row(20230231), row(20230301));
    assertEquals(all.subList(0, 2), ExportText.select(all, null,
        ExportPeriod.own(SearchFilter.NONE, 20230201, 20230228)));
  }

  @Test
  public void range_isThatOfTheMonth_orOfTheEntriesWhereItIsOpen() {
    List<EntryRow> found = Arrays.asList(row(20230131), row(20230231));
    ExportPeriod.Range month = ExportPeriod.range(IN_FOLDER, NOVEMBER, found);
    assertEquals(20261101, month.from);
    assertEquals(20261130, month.to);
    ExportPeriod.Range whole = ExportPeriod.range(SearchFilter.NONE, 0, found);
    assertEquals(20230131, whole.from);
    assertEquals(20230228, whole.to);
    ExportPeriod.Range open = ExportPeriod.range(SearchFilter.NONE.withDates(20230201, null), 0, found);
    assertEquals(20230201, open.from);
    assertEquals(20230228, open.to);
    assertNull(ExportPeriod.range(SearchFilter.NONE, 0, Collections.emptyList()));
  }

  private static String name(SearchFilter filter, String query) {
    return ExportPeriod.name(filter, query, NOVEMBER, TEXTS, Locale.UK);
  }

  @Test
  public void name_saysTheDatesThatAreReallySaved() {
    assertEquals("November 2026", name(IN_FOLDER, null));
    assertEquals("1 Oct 2026 – 5 Nov 2026", name(ExportPeriod.own(IN_FOLDER, 20261001, 20261105), null));
    assertEquals("October 2026", name(ExportPeriod.own(IN_FOLDER, 20261001, 20261031), null));
    assertEquals("5 Oct 2026", name(ExportPeriod.own(IN_FOLDER, 20261005, 20261005), null));
    assertEquals("2026", name(SearchFilter.NONE.withYear(2026), null));
    assertEquals("", name(SearchFilter.NONE, " "));
    assertEquals("travel", name(TRAVEL, null));
    assertEquals("travel, 2026", name(TRAVEL.withYear(2026), null));
    assertEquals("rain, October 2026", name(TRAVEL.withMonth(2026, 9), "rain "));
  }

  @Test
  public void heading_alwaysHasDates() {
    ExportPeriod.Range range = new ExportPeriod.Range(20240229, 20261120);
    assertEquals("29 Feb 2024 – 20 Nov 2026",
        ExportPeriod.heading(SearchFilter.NONE, null, 0, range, TEXTS, Locale.UK));
    assertEquals("travel, 29 Feb 2024 – 20 Nov 2026",
        ExportPeriod.heading(TRAVEL, null, 0, range, TEXTS, Locale.UK));
    assertEquals("November 2026",
        ExportPeriod.heading(IN_FOLDER, null, NOVEMBER, range, TEXTS, Locale.UK));
  }

  @Test
  public void isSearch_ignoresDatesAndTheMonth() {
    assertFalse(ExportPeriod.isSearch(IN_FOLDER, null));
    assertFalse(ExportPeriod.isSearch(SearchFilter.NONE.withYear(2026), "  "));
    assertTrue(ExportPeriod.isSearch(TRAVEL, null));
    assertTrue(ExportPeriod.isSearch(SearchFilter.NONE, "rain"));
  }
}
