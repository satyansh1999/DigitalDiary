package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** JVM tests for {@link Tags}, {@link TagUse} and {@link TextFold}. */
public class TagsTest {

  static EntryRow row(int date, String title, String text, String... tags) {
    EntryRow row = new EntryRow();
    row.id = java.util.UUID.randomUUID();
    row.year = Days.year(date);
    row.month = Days.month(date);
    row.day = Days.day(date);
    row.title = title;
    row.text = text;
    row.tags = Tags.encode(Arrays.asList(tags));
    return row;
  }

  @Test
  public void cleanDropsHashAndExtraSpaces() {
    assertEquals("summer trip", Tags.clean("  # summer \n  trip "));
    assertNull(Tags.clean(" ## "));
    assertNull(Tags.clean(null));
    assertEquals(Tags.MAX_LENGTH, Tags.clean(String.join("", Collections.nCopies(80, "a"))).length());
    // Never cut through an emoji.
    String emoji = Tags.clean(String.join("", Collections.nCopies(49, "a")) + "😀b");
    assertEquals(49, emoji.length());
  }

  @Test
  public void encodeAndDecodeKeepOrderAndDropRepeats() {
    String stored = Tags.encode(Arrays.asList("Family", "summer trip", "FAMILY", " "));
    assertEquals("Family\nsummer trip", stored);
    assertEquals(Arrays.asList("Family", "summer trip"), Tags.decode(stored));
    assertTrue(Tags.decode(null).isEmpty());
    assertTrue(Tags.decode("").isEmpty());
  }

  @Test
  public void caseAndUnicodeFormDontMatterButAccentsDo() {
    assertEquals(Tags.key("CAFÉ"), Tags.key("cafe\u0301"));
    assertNotEquals(Tags.key("café"), Tags.key("cafe"));
  }

  @Test
  public void addedTagsAndHashtagsAreOneList() {
    assertEquals(Arrays.asList("Travel", "Goa", "काम"),
        Tags.of("Travel", "#travel day", "in #Goa for #काम and #goa"));
  }

  @Test
  public void useCountsAnEntryOnceAndPutsTheLatestTagFirst() {
    List<TagUse> uses = TagUse.of(Arrays.asList(
        row(20260001, "", "#work"), row(20260002, "", "#Travel #work", "travel"),
        row(20260003, "", "#travel")));
    assertEquals("travel", uses.get(0).tag);
    assertEquals(2, uses.get(0).count);
    assertEquals("work", uses.get(1).tag);
    assertEquals(2, uses.get(1).count);
  }

  @Test
  public void foldIgnoresCaseAndAccentsButKeepsHindiVowels() {
    assertEquals("ecole cafe", TextFold.fold("École CAFÉ"));
    assertNotEquals(TextFold.fold("काम"), TextFold.fold("कम"));
    TextFold folded = TextFold.of("aÉb");
    assertEquals(1, folded.originalIndex(folded.text.indexOf('e')));
    assertEquals(3, folded.originalIndex(folded.text.length()));
  }
}
