package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** JVM tests for {@link HomeRow}: the collapsible years of the home list. */
public class HomeRowTest {

  private static FolderSummary month(int year, int month, int entries) {
    FolderSummary summary = new FolderSummary();
    summary.folder = new DiaryEntry();
    summary.folder.setYear(year);
    summary.folder.setMonth(month);
    summary.entryCount = entries;
    return summary;
  }

  private static final List<FolderSummary> MONTHS = Arrays.asList(
      month(2026, 11, 4), month(2026, 2, 3), month(2025, 6, 10), month(2023, 0, 0));

  /** One line, e.g. "Y2026 open new 7 | M11 | M2 | Y2025 10". */
  private static String describe(Map<Integer, Boolean> toggled) {
    StringBuilder text = new StringBuilder();
    for (HomeRow row : HomeRow.years(MONTHS, toggled)) {
      if (text.length() > 0) text.append(" | ");
      if (row.type == HomeRow.MONTH) {
        text.append("M").append(row.month.folder.getMonth());
      } else {
        text.append("Y").append(row.year).append(row.open ? " open" : "")
            .append(row.newest ? " new " : " ").append(row.count);
      }
    }
    return text.toString();
  }

  @Test
  public void onlyTheLatestYearIsOpenAtFirst() {
    assertEquals("Y2026 open new 7 | M11 | M2 | Y2025 10 | Y2023 0", describe(Collections.emptyMap()));
  }

  @Test
  public void toggledYearsKeepTheirState() {
    assertEquals("Y2026 new 7 | Y2025 10 | Y2023 0",
        describe(Collections.singletonMap(2026, false)));
    assertEquals("Y2026 open new 7 | M11 | M2 | Y2025 open 10 | M6 | Y2023 0",
        describe(Collections.singletonMap(2025, true)));
  }

  @Test
  public void noMonthsNoYears() {
    assertTrue(HomeRow.years(Collections.emptyList(), Collections.emptyMap()).isEmpty());
  }

  @Test
  public void aToggledYearIsTheSameRowWithOtherContent() {
    HomeRow open = HomeRow.years(MONTHS, Collections.emptyMap()).get(0);
    HomeRow closed = HomeRow.years(MONTHS, Collections.singletonMap(2026, false)).get(0);
    assertTrue(open.isSameRow(closed));
    assertFalse(open.hasSameContent(closed));
    assertFalse(open.isSameRow(HomeRow.years(MONTHS, Collections.emptyMap()).get(3)));
  }

  @Test
  public void monthsAreMatchedByFolder() {
    List<HomeRow> rows = HomeRow.years(MONTHS, Collections.emptyMap());
    assertTrue(rows.get(1).isSameRow(HomeRow.years(MONTHS, Collections.emptyMap()).get(1)));
    assertFalse(rows.get(1).isSameRow(rows.get(2)));
  }
}
