package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Local (JVM) tests for {@link HashtagParser}. */
public class HashtagParserTest {

  @Test
  public void noTags() {
    assertTrue(HashtagParser.parse(null).isEmpty());
    assertTrue(HashtagParser.parse("").isEmpty());
    assertTrue(HashtagParser.parse("just a day").isEmpty());
    assertTrue(HashtagParser.parse("# heading").isEmpty());
  }

  @Test
  public void findsTagsInOrder() {
    assertEquals(Arrays.asList("trip", "family"), HashtagParser.parse("#trip with the #family"));
  }

  @Test
  public void lettersDigitsAndUnderscore() {
    assertEquals(Collections.singletonList("year_2026"), HashtagParser.parse("#year_2026"));
    assertEquals(Collections.singletonList("_private"), HashtagParser.parse("#_private"));
  }

  @Test
  public void trailingPunctuationEndsTheTag() {
    assertEquals(Arrays.asList("trip", "work", "home", "x"),
        HashtagParser.parse("#trip! (#work), #home. \"#x\""));
    assertEquals(Collections.singletonList("well"), HashtagParser.parse("#well-known"));
  }

  @Test
  public void hashInsideAWordIsIgnored() {
    assertTrue(HashtagParser.parse("abc#def").isEmpty());
    assertTrue(HashtagParser.parse("I code in C#").isEmpty());
    assertTrue(HashtagParser.parse("##double").isEmpty());
    assertTrue(HashtagParser.parse("see page/#top and &#38;").isEmpty());
  }

  @Test
  public void numbersAloneAreNotTags() {
    assertTrue(HashtagParser.parse("issue #1 and #2026").isEmpty());
    assertEquals(Collections.singletonList("2026goals"), HashtagParser.parse("#2026goals"));
  }

  @Test
  public void duplicatesAreCaseInsensitiveFirstSpellingWins() {
    assertEquals(Arrays.asList("Trip", "home"),
        HashtagParser.parse("#Trip #trip #TRIP #home #Home"));
  }

  @Test
  public void otherScripts() {
    assertEquals(Arrays.asList("café", "दिल्ली", "東京", "москва", "مرحبا"),
        HashtagParser.parse("#café #दिल्ली #東京 #москва #مرحبا"));
  }

  @Test
  public void startOfLineAndAfterNewline() {
    assertEquals(Arrays.asList("a1", "b2"), HashtagParser.parse("#a1\n#b2"));
  }

  @Test
  public void overlongTagsAreIgnored() {
    StringBuilder longTag = new StringBuilder();
    for (int i = 0; i < HashtagParser.MAX_TAG_LENGTH + 1; i++) longTag.append('a');
    assertTrue(HashtagParser.parse("#" + longTag).isEmpty());
    assertEquals(1, HashtagParser.parse("#" + longTag.substring(1)).size());
  }

  @Test
  public void queryAddsHash() {
    assertEquals("#trip", HashtagParser.query("trip"));
  }
}
