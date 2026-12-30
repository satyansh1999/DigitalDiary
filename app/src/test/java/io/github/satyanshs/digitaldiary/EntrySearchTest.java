package io.github.satyanshs.digitaldiary;

import static io.github.satyanshs.digitaldiary.TagsTest.row;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/** JVM tests for {@link EntrySearch}, {@link SearchFilter} and {@link Days}. */
public class EntrySearchTest {

  private static final int JUN_1 = Days.number(2026, 5, 1);
  private static final int JUN_30 = Days.number(2026, 5, 30);

  private static List<String> titles(List<EntryRow> rows) {
    List<String> titles = new ArrayList<>();
    for (EntryRow row : rows) titles.add(row.title);
    return titles;
  }

  @Test
  public void nothingAskedShowsTheTwentyLatest() {
    List<EntryRow> rows = new ArrayList<>();
    for (int day = 1; day <= 25; day++) rows.add(row(Days.number(2026, 0, day), "" + day, ""));
    List<EntryRow> found = EntrySearch.find(rows, "  ", SearchFilter.NONE);
    assertEquals(20, found.size());
    assertEquals("25", found.get(0).title);
    assertEquals("6", found.get(19).title);
  }

  @Test
  public void searchIgnoresAccentsInTitleAndText() {
    List<EntryRow> rows = Arrays.asList(row(JUN_1, "Café", ""), row(JUN_30, "b", "at the CAFE"),
        row(JUN_30, "c", "tea"));
    assertEquals(Arrays.asList("b", "Café"), titles(EntrySearch.find(rows, "cafe", SearchFilter.NONE)));
    assertEquals(Arrays.asList("b", "Café"), titles(EntrySearch.find(rows, "café", SearchFilter.NONE)));
  }

  @Test
  public void tagModes() {
    EntryRow both = row(JUN_1, "both", "#goa", "Family");
    EntryRow one = row(JUN_1, "one", "", "family");
    EntryRow none = row(JUN_1, "none", "goa family");
    List<EntryRow> rows = Arrays.asList(both, one, none);
    List<String> tags = Arrays.asList("FAMILY", "Goa");
    assertEquals(Arrays.asList("one", "both"), titles(EntrySearch.find(rows, null,
        SearchFilter.NONE.withTags(tags, SearchFilter.TagMode.ANY))));
    assertEquals(Collections.singletonList("both"), titles(EntrySearch.find(rows, null,
        SearchFilter.NONE.withTags(tags, SearchFilter.TagMode.ALL))));
    assertEquals(Collections.singletonList("none"), titles(EntrySearch.find(rows, null,
        SearchFilter.NONE.withTags(tags, SearchFilter.TagMode.NONE))));
  }

  @Test
  public void severalMoodsAndNoMood() {
    EntryRow good = row(JUN_1, "good", "");
    good.mood = 4;
    EntryRow bad = row(JUN_1, "bad", "");
    bad.mood = 1;
    EntryRow none = row(JUN_1, "none", "");
    SearchFilter filter = SearchFilter.NONE.withMoods(Arrays.asList(4, SearchFilter.NO_MOOD));
    assertTrue(filter.matches(good));
    assertTrue(filter.matches(none));
    assertFalse(filter.matches(bad));
  }

  @Test
  public void datesIncludeBothEnds() {
    SearchFilter june = SearchFilter.NONE.withMonth(2026, 5);
    assertTrue(june.matches(row(JUN_1, "", "")));
    assertTrue(june.matches(row(JUN_30, "", "")));
    assertFalse(june.matches(row(Days.number(2026, 6, 1), "", "")));
    assertFalse(june.matches(row(Days.number(2026, 4, 31), "", "")));
    assertTrue(SearchFilter.NONE.withDates(null, JUN_1).matches(row(19990101, "", "")));
    // An impossible date of an old version still belongs to its month.
    assertTrue(SearchFilter.NONE.withMonth(2021, 1).matches(row(Days.number(2021, 1, 31), "", "")));
  }

  @Test
  public void weekdayAndWholeWord() {
    EntryRow monday = row(JUN_1, "", "The carpet, a CAR"); // 1 June 2026 is a Monday
    assertTrue(SearchFilter.NONE.withWeekday(Calendar.MONDAY).matches(monday));
    assertFalse(SearchFilter.NONE.withWeekday(Calendar.TUESDAY).matches(monday));
    assertTrue(SearchFilter.NONE.withWord("car").matches(monday));
    assertFalse(SearchFilter.NONE.withWord("carp").matches(monday));
  }

  @Test
  public void encodeKeepsEverything() {
    SearchFilter filter = SearchFilter.NONE.withFavoritesOnly(true).withMoods(Arrays.asList(5, 0))
        .withDates(JUN_1, JUN_30).withTags(Arrays.asList("a&b=c", "काम 😀"), SearchFilter.TagMode.ALL)
        .withWeekday(2).withWord("Café");
    SearchFilter read = SearchFilter.decode(filter.encode());
    assertEquals(filter, read);
    assertEquals(Arrays.asList("a&b=c", "काम 😀"), read.tags);
    assertEquals("cafe", read.word);
    assertTrue(SearchFilter.decode(null).isEmpty());
    assertTrue(SearchFilter.decode("mood=x&nonsense&tags=BOTH&from=").isEmpty());
  }

  @Test
  public void dayNumbersAndEpochDaysAgree() {
    for (int date : new int[]{19000301, Days.number(2024, 1, 29), JUN_30, Days.number(9999, 11, 31)}) {
      assertEquals(date, Days.fromEpochDay(Days.toEpochDay(date)));
    }
    assertEquals(1, Days.toEpochDay(Days.number(2027, 0, 1)) - Days.toEpochDay(Days.number(2026, 11, 31)));
  }
}
