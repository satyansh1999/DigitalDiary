package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Local (JVM) tests for {@link EntryDateComparator} and the date-label helper
 * {@link MainActivity#getOrdinalSuffix(int)}.
 */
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
  public void sameDateComparesEqual() {
    assertEquals(0, comparator.compare(entry(15, 3, 2022), entry(15, 3, 2022)));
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

  @Test
  public void ordinalSuffix() {
    assertEquals("st", MainActivity.getOrdinalSuffix(1));
    assertEquals("nd", MainActivity.getOrdinalSuffix(2));
    assertEquals("rd", MainActivity.getOrdinalSuffix(3));
    assertEquals("th", MainActivity.getOrdinalSuffix(4));
    assertEquals("th", MainActivity.getOrdinalSuffix(11));
    assertEquals("th", MainActivity.getOrdinalSuffix(12));
    assertEquals("th", MainActivity.getOrdinalSuffix(13));
    assertEquals("st", MainActivity.getOrdinalSuffix(21));
    assertEquals("nd", MainActivity.getOrdinalSuffix(22));
    assertEquals("rd", MainActivity.getOrdinalSuffix(23));
    assertEquals("st", MainActivity.getOrdinalSuffix(31));
  }
}
