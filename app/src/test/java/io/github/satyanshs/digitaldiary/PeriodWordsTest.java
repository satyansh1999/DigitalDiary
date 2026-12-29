package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** JVM tests for {@link PeriodWords}, {@link WordIndex} and {@link CommonWords}. */
public class PeriodWordsTest {

  private static final int TODAY = 20261230;

  private final List<EntryRow> mRows = new ArrayList<>();

  /** One entry a day from {@code from}. */
  private void add(int from, String... texts) {
    long day = Days.toEpochDay(from);
    for (String text : texts) mRows.add(TagsTest.row(Days.fromEpochDay(day++), "", text));
  }

  private void addFilling(int from, int count) {
    String[] texts = new String[count];
    Arrays.fill(texts, "the");
    add(from, texts);
  }

  private PeriodWords words(StatsPeriod.Kind kind, String... hidden) {
    return words(StatsPeriod.of(kind, 0, TODAY, Calendar.SUNDAY), hidden);
  }

  private PeriodWords words(StatsPeriod period, String... hidden) {
    Set<String> hiddenWords = new java.util.HashSet<>(Arrays.asList(hidden));
    return DiaryStats.compute(mRows, period, Calendar.SUNDAY, hiddenWords).periodWords;
  }

  private static String text(PeriodWords words) {
    StringBuilder out = new StringBuilder(words.kind + ":");
    for (PeriodWords.Word word : words.words) {
      out.append(' ').append(word.spelling).append('=').append(word.entries);
    }
    return out.toString();
  }

  @Test
  public void needsFiveEntriesHereAndTwentyInAll() {
    addFilling(20250101, 15);
    add(20260101, "garden", "garden", "garden", "garden");
    assertEquals("TOO_FEW_ENTRIES:", text(words(StatsPeriod.Kind.YEAR))); // 4 here, 19 in all
    add(20260105, "garden");
    assertEquals("OF_THIS_PERIOD: garden=5", text(words(StatsPeriod.Kind.YEAR)));
    mRows.remove(0);
    assertEquals("TOO_FEW_ENTRIES:", text(words(StatsPeriod.Kind.YEAR)));
    assertEquals("TOO_FEW_ENTRIES:", text(words(StatsPeriod.Kind.ALL)));
  }

  @Test
  public void theRatioWorkedOutByHand() {
    // 5 of 9 entries here (5.5/10), 4 of 44 in the rest (4.5/45): 0.55 / 0.1.
    assertEquals(5.5, PeriodWords.ratio(5, 9, 4, 44), 1e-9);
    // Never in the rest: (3.5/8) / (0.5/16) = 14, not infinite.
    assertEquals(14, PeriodWords.ratio(3, 7, 0, 15), 1e-9);
  }

  @Test
  public void aWordAsCommonElsewhereIsLeftOut() {
    // "tea" is in every entry of both years, "piano" in 6 of 10 here and in 1 of 10 there.
    for (int i = 0; i < 10; i++) {
      add(20250101 + i, i == 0 ? "tea piano" : "tea");
      add(20260101 + i, i < 6 ? "tea piano" : "tea");
    }
    assertEquals("OF_THIS_PERIOD: piano=6", text(words(StatsPeriod.Kind.YEAR)));
  }

  @Test
  public void twoEntriesAreNotEnoughAndRepeatingInOneEntryDoesNotHelp() {
    addFilling(20250101, 20);
    add(20260101, "kite kite kite kite", "kite", "lamp", "lamp", "lamp lamp");
    assertEquals("OF_THIS_PERIOD: lamp=3", text(words(StatsPeriod.Kind.YEAR)));
  }

  @Test
  public void manyEntriesComeBeforeARareWordOfThisPeriodOnly() {
    // rare: 3 × ln((3.5/21)/(0.5/21)) = 3 × ln 7 = 5.8; garden: 15 × ln(15.5/4.5) = 18.6.
    for (int i = 0; i < 20; i++) {
      add(20250101 + i, i < 4 ? "garden" : "the");
      add(20260101 + i, (i < 15 ? "garden " : "") + (i < 3 ? "rare" : ""));
    }
    assertEquals("OF_THIS_PERIOD: garden=15 rare=3", text(words(StatsPeriod.Kind.YEAR)));
  }

  @Test
  public void allShowsTheMostUsedWords() {
    addFilling(20250101, 16);
    add(20260101, "tea and garden", "tea and Garden", "TEA, garden!", "tea", "the of 2026 x 10:30");
    assertEquals("MOST_USED: tea=4 garden=3", text(words(StatsPeriod.Kind.ALL)));
  }

  @Test
  public void aPeriodWithTheWholeDiaryHasNothingToCompareWith() {
    addFilling(20260101, 17);
    add(20260201, "tea", "tea", "tea");
    assertEquals("MOST_USED: tea=3", text(words(StatsPeriod.Kind.YEAR)));
  }

  @Test
  public void hiddenWordsMakeRoomForOthers() {
    addFilling(20250101, 15);
    add(20260101, "tea garden", "tea garden", "tea garden", "tea", "tea");
    assertEquals("OF_THIS_PERIOD: garden=3", text(words(StatsPeriod.Kind.YEAR, "tea")));
  }

  @Test
  public void wordsKeepTheirAccentsButCountTogether() {
    addFilling(20250101, 15);
    add(20260101, "cafe", "Cafe", "at the Café", "x", "x");
    PeriodWords words = words(StatsPeriod.Kind.YEAR);
    assertEquals("OF_THIS_PERIOD: café=3", text(words));
    assertEquals("cafe", words.words.get(0).word);
    // Search finds exactly these entries with it.
    SearchFilter filter = SearchFilter.NONE.withDates(20260101, TODAY)
        .withWord(words.words.get(0).word);
    assertEquals(3, EntrySearch.find(mRows, "", SearchFilter.decode(filter.encode())).size());
  }

  @Test
  public void hindiWordsAreCountedAndCommonOnesIgnored() {
    addFilling(20250101, 15);
    add(20260101, "आज मैं पहाड़ गया", "मैं और पहाड़", "पहाड़ है", "aaj main bahut khush hoon", "nahi");
    PeriodWords words = words(StatsPeriod.Kind.YEAR);
    assertEquals(1, words.words.size());
    assertEquals(TextFold.fold("पहाड़"), words.words.get(0).word);
    assertEquals(3, words.words.get(0).entries);
  }

  @Test
  public void futureEntriesDontCount() {
    addFilling(20250101, 14);
    add(20260101, "tea", "tea", "tea", "tea", "tea");
    add(20261231, "tea");
    assertEquals("TOO_FEW_ENTRIES:", text(words(StatsPeriod.Kind.YEAR)));
  }

  @Test
  public void commonWords() {
    for (String word : new String[]{"the", "today", "don't", "don\u2019t", "i'm", "it's", "today's",
        "she'll", "है", "मैं", "नहीं", "hai", "nahi", "kyunki"}) {
      assertTrue(word, CommonWords.contains(TextFold.fold(word)));
      assertFalse(word, WordIndex.isCounted(TextFold.fold(word)));
    }
    for (String word : new String[]{"garden", "piano", "mom", "मां", "ham", "log", "hospital", "3pm"}) {
      assertTrue(word, WordIndex.isCounted(TextFold.fold(word)));
    }
    for (String word : new String[]{"x", "7", "2026", "10:30", "3.5", "क"}) {
      assertFalse(word, WordIndex.isCounted(TextFold.fold(word)));
    }
  }

  @Test
  public void emptyIndex() {
    assertEquals(0, new WordIndex(Collections.<EntryRow>emptyList()).size());
  }
}
