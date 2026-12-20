package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Local (JVM) tests for {@link EntryDateComparator}. */
public class EntryDateComparatorTest {

  private final EntryDateComparator comparator = new EntryDateComparator();

  private static DiaryEntry entry(int day, int month, int year) {
    DiaryEntry e = new DiaryEntry();
    e.setDay(day);
    e.setMonth(month);
    e.setYear(year);
    return e;
  }

  @Test
  public void yearDecidesFirst() {
    assertTrue(comparator.compare(entry(31, 11, 2020), entry(1, 0, 2021)) < 0);
    assertTrue(comparator.compare(entry(1, 0, 2021), entry(31, 11, 2020)) > 0);
  }

  @Test
  public void monthDecidesWhenYearsMatch() {
    assertTrue(comparator.compare(entry(31, 0, 2021), entry(1, 1, 2021)) < 0);
    assertTrue(comparator.compare(entry(1, 1, 2021), entry(31, 0, 2021)) > 0);
  }

  @Test
  public void dayDecidesWhenYearAndMonthMatch() {
    assertTrue(comparator.compare(entry(2, 5, 2021), entry(10, 5, 2021)) < 0);
    assertTrue(comparator.compare(entry(10, 5, 2021), entry(2, 5, 2021)) > 0);
  }

  @Test
  public void sameRowComparesEqual() {
    DiaryEntry e = entry(15, 3, 2022);
    assertEquals(0, comparator.compare(e, e));
  }

  @Test
  public void sameDayIsOrderedByCreationTime() {
    DiaryEntry first = entry(15, 3, 2022);
    first.setCreatedAt(1000);
    first.setId(UUID.fromString("ffffffff-0000-0000-0000-000000000000"));
    DiaryEntry second = entry(15, 3, 2022);
    second.setCreatedAt(2000);
    second.setId(UUID.fromString("00000000-0000-0000-0000-000000000000"));

    assertTrue(comparator.compare(first, second) < 0);
    assertTrue(comparator.compare(second, first) > 0);
  }

  @Test
  public void sameDayAndCreationTimeIsOrderedByIdText() {
    DiaryEntry a = entry(15, 3, 2022);
    a.setId(UUID.fromString("0a000000-0000-0000-0000-000000000000"));
    DiaryEntry b = entry(15, 3, 2022);
    // UUID.compareTo would put this one first (signed most significant bits); text order does not.
    b.setId(UUID.fromString("f0000000-0000-0000-0000-000000000000"));

    assertTrue(comparator.compare(a, b) < 0);
    assertTrue(comparator.compare(b, a) > 0);
  }

  @Test
  public void previewsUseTheSameOrder() {
    EntryPreview a = new EntryPreview();
    a.year = 2022; a.month = 3; a.day = 15; a.createdAt = 5;
    a.id = UUID.fromString("ffffffff-0000-0000-0000-000000000000");
    EntryPreview b = new EntryPreview();
    b.year = 2022; b.month = 3; b.day = 15; b.createdAt = 6;
    b.id = UUID.fromString("00000000-0000-0000-0000-000000000000");
    EntryPreview c = new EntryPreview();
    c.year = 2022; c.month = 3; c.day = 14; c.createdAt = 9;
    c.id = UUID.randomUUID();
    List<EntryPreview> list = new ArrayList<>(Arrays.asList(b, a, c));

    Collections.sort(list, EntryDateComparator.PREVIEWS);

    assertEquals(Arrays.asList(c, a, b), list);
  }

  @Test
  public void previewsOnTheSameDayWithoutCreatedAtUseRowIdBeforeId() {
    EntryPreview first = new EntryPreview();
    first.year = 2020; first.month = 1; first.day = 2; first.rowId = 1;
    first.id = UUID.fromString("ffffffff-0000-0000-0000-000000000000");
    EntryPreview second = new EntryPreview();
    second.year = 2020; second.month = 1; second.day = 2; second.rowId = 2;
    second.id = UUID.fromString("00000000-0000-0000-0000-000000000000");
    List<EntryPreview> list = new ArrayList<>(Arrays.asList(second, first));

    Collections.sort(list, EntryDateComparator.PREVIEWS);

    assertEquals(Arrays.asList(first, second), list);
  }

  @Test
  public void sortsOldestFirst() {
    DiaryEntry a = entry(5, 0, 2020);
    DiaryEntry b = entry(1, 11, 2020);
    DiaryEntry c = entry(1, 0, 2021);
    DiaryEntry d = entry(2, 0, 2021);
    List<DiaryEntry> list = new ArrayList<>(Arrays.asList(d, b, c, a));

    Collections.sort(list, comparator);

    assertEquals(Arrays.asList(a, b, c, d), list);
  }
}
