package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** JVM tests for {@link SearchChips}, {@link DateChoice} and {@link TagChoice}. */
public class SearchChipsTest {

  private static final int TODAY = Days.number(2026, 11, 30);
  private static final SearchFilter ALL = SearchFilter.NONE;
  private static final Map<Integer, String> WORDS = new HashMap<>();

  static {
    WORDS.put(R.string.search_filter_dates, "Dates");
    WORDS.put(R.string.search_filter_tags, "Tags");
    WORDS.put(R.string.search_filter_mood, "Mood");
    WORDS.put(R.string.search_filter_favourites, "Favourites");
    WORDS.put(R.string.search_tags_none, "No tags");
    WORDS.put(R.string.search_no_mood, "No mood");
    WORDS.put(R.string.mood_4, "Good");
    WORDS.put(R.string.mood_5, "Great");
    WORDS.put(R.string.search_weekday_value, "%1$ss");
    WORDS.put(R.string.search_word_value, "Word: %1$s");
    WORDS.put(R.string.search_dates_from, "From %1$s");
    WORDS.put(R.string.search_dates_until, "Until %1$s");
    WORDS.put(R.string.search_dates_between, "%1$s – %2$s");
    WORDS.put(R.string.title_search, "Search");
    WORDS.put(R.plurals.tags_chip_description, "%d tags");
    WORDS.put(R.plurals.search_mood_count, "%d moods");
  }

  private static final SearchChips.Texts TEXTS = new SearchChips.Texts() {
    @NonNull
    @Override
    public String get(int text, Object... arguments) {
      return String.format(Locale.UK, WORDS.get(text), arguments);
    }

    @NonNull
    @Override
    public String count(int text, int count) {
      return String.format(Locale.UK, WORDS.get(text), count);
    }
  };

  private static String label(SearchChips.Chip chip, SearchFilter filter) {
    return SearchChips.label(chip, filter, TEXTS, Locale.UK);
  }

  private static SearchFilter tags(SearchFilter.TagMode mode, String... tags) {
    return ALL.withTags(Arrays.asList(tags), mode);
  }

  @Test
  public void setChipsComeFirst() {
    assertEquals(Arrays.asList(SearchChips.Chip.DATES, SearchChips.Chip.TAGS,
        SearchChips.Chip.MOOD, SearchChips.Chip.FAVOURITES), SearchChips.order(ALL, true));
    assertEquals(Arrays.asList(SearchChips.Chip.TAGS, SearchChips.Chip.FAVOURITES,
        SearchChips.Chip.WEEKDAY, SearchChips.Chip.WORD, SearchChips.Chip.DATES,
        SearchChips.Chip.MOOD), SearchChips.order(tags(SearchFilter.TagMode.ANY, "a")
        .withFavoritesOnly(true).withWeekday(Calendar.MONDAY).withWord("garden"), true));
  }

  @Test
  public void tagsChipNeedsATagOrATagFilter() {
    assertFalse(SearchChips.order(ALL, false).contains(SearchChips.Chip.TAGS));
    assertTrue(SearchChips.order(tags(SearchFilter.TagMode.NONE), false)
        .contains(SearchChips.Chip.TAGS));
  }

  @Test
  public void labels() {
    assertEquals("Dates", label(SearchChips.Chip.DATES, ALL));
    assertEquals("travel", label(SearchChips.Chip.TAGS, tags(SearchFilter.TagMode.ANY, "travel")));
    assertEquals("2 tags", label(SearchChips.Chip.TAGS, tags(SearchFilter.TagMode.ALL, "a", "b")));
    assertEquals("No tags", label(SearchChips.Chip.TAGS, tags(SearchFilter.TagMode.NONE)));
    assertEquals("Good", label(SearchChips.Chip.MOOD, ALL.withMoods(Collections.singletonList(4))));
    assertEquals("No mood", label(SearchChips.Chip.MOOD, ALL.withMoods(Collections.singletonList(0))));
    assertEquals("2 moods", label(SearchChips.Chip.MOOD, ALL.withMoods(Arrays.asList(0, 5))));
    assertEquals("No mood, Great", SearchChips.spokenValue(SearchChips.Chip.MOOD,
        ALL.withMoods(Arrays.asList(5, 0)), TEXTS, Locale.UK));
    assertEquals("Mondays", label(SearchChips.Chip.WEEKDAY, ALL.withWeekday(Calendar.MONDAY)));
    assertEquals("Word: garden", label(SearchChips.Chip.WORD, ALL.withWord("Garden")));
  }

  @Test
  public void dateLabels() {
    assertEquals("2025", label(SearchChips.Chip.DATES, ALL.withYear(2025)));
    assertEquals("February 2026", label(SearchChips.Chip.DATES, ALL.withMonth(2026, 1)));
    // Own dates end on the real last day.
    assertEquals("June 2026", label(SearchChips.Chip.DATES,
        ALL.withDates(Days.number(2026, 5, 1), Days.number(2026, 5, 30))));
    int third = Days.number(2026, 11, 3);
    assertEquals(date(third), label(SearchChips.Chip.DATES, ALL.withDates(third, third)));
    assertEquals(date(third) + " – " + date(TODAY),
        label(SearchChips.Chip.DATES, ALL.withDates(third, TODAY)));
    assertEquals("From " + date(third), label(SearchChips.Chip.DATES, ALL.withDates(third, null)));
    assertEquals("Until " + date(third), label(SearchChips.Chip.DATES, ALL.withDates(null, third)));
    // The end of February as the statistics may give it.
    assertEquals("Until " + date(Days.number(2026, 1, 28)),
        label(SearchChips.Chip.DATES, ALL.withDates(null, Days.monthEnd(2026, 1))));
  }

  private static String date(int date) {
    return DateLabels.shortDate(Days.year(date), Days.month(date), Days.day(date), Locale.UK);
  }

  @Test
  public void everyChipCanBeRemovedAlone() {
    SearchFilter filter = tags(SearchFilter.TagMode.ALL, "a").withYear(2025).withWord("garden")
        .withMoods(Collections.singletonList(1)).withFavoritesOnly(true).withWeekday(2);
    SearchFilter left = filter;
    for (SearchChips.Chip chip : SearchChips.Chip.values()) {
      SearchFilter without = SearchChips.without(chip, filter);
      for (SearchChips.Chip other : SearchChips.Chip.values()) {
        assertEquals(other != chip, SearchChips.isSet(other, without));
      }
      left = SearchChips.without(chip, left);
    }
    assertTrue(left.isEmpty());
  }

  @Test
  public void nameOfWhatIsFound() {
    assertEquals("harbour", name(" harbour ", ALL.withYear(2025)));
    assertEquals("travel", name("", tags(SearchFilter.TagMode.ANY, "travel")));
    assertEquals("2025", name(" ", ALL.withYear(2025)));
    assertEquals("garden", name("", ALL.withWord("garden")));
    assertEquals("Search", name("", ALL.withYear(2025).withFavoritesOnly(true)));
    assertEquals("Search", name("", ALL));
  }

  private static String name(String query, SearchFilter filter) {
    return SearchChips.resultName(query, filter, TEXTS, Locale.UK);
  }

  // ===== DateChoice =====

  private static final List<DateChoice> CHOICES = DateChoice.all(Arrays.asList(2026, 2025, 2023), TODAY);

  private static DateChoice.Kind chosen(SearchFilter filter) {
    return DateChoice.chosen(CHOICES, filter).kind;
  }

  @Test
  public void dateChoicesListEveryYearOnce() {
    assertEquals(6, CHOICES.size());
    assertEquals(DateChoice.Kind.THIS_YEAR, CHOICES.get(2).kind);
    assertEquals(2025, CHOICES.get(3).year);
    assertEquals(2023, CHOICES.get(4).year);
    assertEquals(DateChoice.Kind.OWN, CHOICES.get(5).kind);
  }

  @Test
  public void everyDateChoiceIsRecognisedAgain() {
    for (DateChoice choice : CHOICES) {
      if (choice.kind == DateChoice.Kind.OWN) continue;
      assertEquals(choice, DateChoice.chosen(CHOICES, choice.applyTo(ALL.withMonth(2020, 1))));
    }
    assertEquals(ALL.withMonth(2026, 11), CHOICES.get(1).applyTo(ALL));
    assertEquals(ALL.withYear(2026), CHOICES.get(2).applyTo(ALL));
  }

  @Test
  public void otherDatesAreOwnDates() {
    assertEquals(DateChoice.Kind.OWN, chosen(ALL.withMonth(2025, 11)));
    assertEquals(DateChoice.Kind.OWN, chosen(ALL.withYear(2024)));
    assertEquals(DateChoice.Kind.OWN, chosen(ALL.withDates(TODAY, null)));
    assertEquals(DateChoice.Kind.OWN,
        chosen(ALL.withDates(Days.number(2025, 0, 1), Days.number(2026, 11, 31))));
    assertEquals(DateChoice.Kind.ANY, chosen(ALL.withFavoritesOnly(true)));
  }

  @Test
  public void realDateEndsWithTheMonth() {
    assertEquals(Integer.valueOf(20240229), DateChoice.realDate(Days.monthEnd(2024, 1)));
    assertEquals(Integer.valueOf(20261230), DateChoice.realDate(TODAY));
  }

  // ===== TagChoice =====

  private static final List<TagUse> KNOWN = TagUse.of(Arrays.asList(
      TagsTest.row(TODAY - 2, "", "#work"), TagsTest.row(TODAY - 1, "", "", "Café", "travel"),
      TagsTest.row(TODAY, "", "", "travel")));

  private static String list(SearchFilter filter, String typed) {
    StringBuilder out = new StringBuilder();
    for (TagChoice choice : TagChoice.list(KNOWN, filter, typed)) {
      out.append(choice.chosen ? "+" : "").append(choice.tag).append(choice.count).append(' ');
    }
    return out.toString().trim();
  }

  @Test
  public void tagsMostRecentFirstWithTheChosenOnesTicked() {
    assertEquals("travel2 Café1 work1", list(ALL, null));
    assertEquals("travel2 +Café1 work1", list(tags(SearchFilter.TagMode.ANY, "CAFÉ"), ""));
    // A tag that is no longer in the diary can still be unticked.
    assertEquals("+gone0 travel2 Café1 work1", list(tags(SearchFilter.TagMode.ANY, "gone"), ""));
  }

  @Test
  public void typingNarrowsTheTags() {
    assertEquals("Café1", list(ALL, " #cafe"));
    assertEquals("", list(ALL, "xyz"));
  }

  @Test
  public void tickingATag() {
    SearchFilter all = tags(SearchFilter.TagMode.ALL, "travel");
    assertEquals(tags(SearchFilter.TagMode.ALL, "travel", "work"), TagChoice.toggle(all, "work"));
    assertFalse(TagChoice.toggle(all, "Travel").hasTags());
    // "No tags" ends when one is chosen.
    assertEquals(tags(SearchFilter.TagMode.ANY, "work"),
        TagChoice.toggle(tags(SearchFilter.TagMode.NONE), "work"));
  }
}
