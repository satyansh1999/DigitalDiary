package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** JVM tests for {@link SearchSnippet}. */
public class SearchSnippetTest {

  private static String match(SearchSnippet s) {
    return s.text.substring(s.matchStart, s.matchEnd);
  }

  @Test
  public void matchNearStartIsKeptInPlace() {
    SearchSnippet s = SearchSnippet.of("Went to the Beach today", "beach");
    assertEquals("Went to the Beach today", s.text);
    assertTrue(s.hasMatch());
    assertEquals("Beach", match(s));
  }

  @Test
  public void caseInsensitiveAndTrimmed() {
    SearchSnippet s = SearchSnippet.of("A HAPPY day", "  happy ");
    assertEquals("HAPPY", match(s));
  }

  @Test
  public void deepMatchGetsEllipsisAndWordBoundary() {
    String text = "Lorem ipsum dolor sit amet consectetur adipiscing elit sed do eiusmod "
        + "tempor and then the #trip began";
    SearchSnippet s = SearchSnippet.of(text, "#trip");
    assertTrue(s.text.startsWith(SearchSnippet.ELLIPSIS));
    assertEquals("#trip", match(s));
    // Starts at the beginning of a word.
    assertTrue(s.text.charAt(1) != ' ');
    assertEquals(' ', text.charAt(text.indexOf(s.text.substring(1)) - 1));
    assertTrue(s.matchStart <= SearchSnippet.CONTEXT_BEFORE + 1);
  }

  @Test
  public void deepMatchWithoutSpacesCutsMidWord() {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 100; i++) text.append('x');
    text.append("needle");
    SearchSnippet s = SearchSnippet.of(text.toString(), "needle");
    assertEquals("needle", match(s));
    assertEquals(SearchSnippet.CONTEXT_BEFORE + 1, s.matchStart);
  }

  @Test
  public void lineBreaksBecomeSpaces() {
    SearchSnippet s = SearchSnippet.of("one\ntwo\r\nthree", "two");
    assertEquals("one two  three", s.text);
    assertEquals("two", match(s));
  }

  @Test
  public void noMatchOrBlankQuery() {
    assertFalse(SearchSnippet.of("text", "zzz").hasMatch());
    assertFalse(SearchSnippet.of("text", "  ").hasMatch());
    assertFalse(SearchSnippet.of("text", null).hasMatch());
    SearchSnippet s = SearchSnippet.of(null, "a");
    assertEquals("", s.text);
    assertFalse(s.hasMatch());
  }

  @Test
  public void ignoresAccentsAndHighlightsTheOriginalLetters() {
    SearchSnippet s = SearchSnippet.of("Au Café Müller", "cafe mu");
    assertEquals("Café Mü", s.text.substring(s.matchStart, s.matchEnd));
    s = SearchSnippet.of("cafe\u0301 noir", "café"); // e + combining accent
    assertEquals("cafe\u0301", s.text.substring(s.matchStart, s.matchEnd));
  }

  @Test
  public void deepMatchIsShownWithBothEndsCut() {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 1000; i++) text.append("filler ");
    text.append("needle ");
    for (int i = 0; i < 1000; i++) text.append("filler ");
    SearchSnippet s = SearchSnippet.of(text.toString(), "NEEDLE");
    assertEquals("needle", s.text.substring(s.matchStart, s.matchEnd));
    assertTrue(s.text.startsWith("…"));
    assertTrue(s.text.endsWith("…"));
    assertTrue(s.text.length() < 500);
  }

  @Test
  public void wholeWordOnly() {
    SearchSnippet s = SearchSnippet.ofWord("carpet, car and cart", "car");
    assertEquals(8, s.matchStart);
    assertFalse(SearchSnippet.ofWord("carpet", "car").hasMatch());
  }

  @Test
  public void titlesAreNeverCut() {
    String title = "A very long title that goes on and on until at last it reaches the Café";
    SearchSnippet s = SearchSnippet.whole(title, " CAFE");
    assertEquals(title, s.text);
    assertEquals("Café", match(s));
    assertFalse(SearchSnippet.whole(title, "tea").hasMatch());
    assertFalse(SearchSnippet.whole(title, " ").hasMatch());
  }
}
