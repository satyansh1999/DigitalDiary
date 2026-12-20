package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DictationTextTest {

  /** Applies the insertion and returns the new text with "|" marking the cursor. */
  private static String dictate(String existing, int cursor, String segment) {
    return dictate(existing, cursor, cursor, segment);
  }

  private static String dictate(String existing, int selStart, int selEnd, String segment) {
    DictationText.Insertion insertion = DictationText.insert(existing, selStart, selEnd, segment);
    String result = insertion.applyTo(existing);
    return result.substring(0, insertion.cursor) + "|" + result.substring(insertion.cursor);
  }

  @Test
  public void emptyField_capitalises() {
    assertEquals("Hello world|", dictate("", 0, "hello world"));
  }

  @Test
  public void startOfField_capitalisesAndSpacesBeforeExistingWord() {
    assertEquals("Today| was fine", dictate("was fine", 0, "today"));
  }

  @Test
  public void cursorAtEnd_addsSpaceKeepsCase() {
    assertEquals("I went to the park|", dictate("I went", 6, "to the park"));
  }

  @Test
  public void cursorAtEnd_negativeMeansEnd() {
    assertEquals("I went home|", dictate("I went", -1, "home"));
  }

  @Test
  public void afterSentenceEnd_capitalises() {
    assertEquals("It rained. Then sun|", dictate("It rained.", 10, "then sun"));
    assertEquals("Wow! Great|", dictate("Wow!", 4, "great"));
    assertEquals("Really? Yes|", dictate("Really?", 7, "yes"));
  }

  @Test
  public void afterSentenceEndAndClosingQuote_capitalises() {
    assertEquals("He said \"Hi.\" Then left|", dictate("He said \"Hi.\"", 13, "then left"));
  }

  @Test
  public void afterComma_doesNotCapitalise() {
    assertEquals("Well, maybe|", dictate("Well,", 5, "maybe"));
  }

  @Test
  public void afterWhitespace_noDoubleSpace() {
    assertEquals("It rained. Then|", dictate("It rained. ", 11, "then"));
    assertEquals("one two|", dictate("one ", 4, "two"));
  }

  @Test
  public void afterNewLine_capitalisesWithoutSpace() {
    assertEquals("First line\nSecond|", dictate("First line\n", 11, "second"));
  }

  @Test
  public void midWordCursor_spacesOnBothSides() {
    assertEquals("hel there| lo", dictate("hello", 3, "there"));
  }

  @Test
  public void middleOfText_beforeSpace_noExtraSpaceAfter() {
    assertEquals("one two| three", dictate("one three", 3, "two"));
  }

  @Test
  public void beforePunctuation_noSpaceAfter() {
    assertEquals("I saw them|.", dictate("I saw.", 5, "them"));
  }

  @Test
  public void consecutiveSegments_joinWithOneSpace() {
    String text = "";
    DictationText.Insertion first = DictationText.insert(text, 0, 0, "good morning");
    text = first.applyTo(text);
    DictationText.Insertion second = DictationText.insert(text, first.cursor, first.cursor, "how are you");
    assertEquals("Good morning how are you", second.applyTo(text));
    assertEquals(text.length() + " how are you".length(), second.cursor);
  }

  @Test
  public void selection_isReplaced() {
    assertEquals("I felt happy| today", dictate("I felt sad today", 7, 10, "happy"));
    // Reversed selection works too.
    assertEquals("I felt happy| today", dictate("I felt sad today", 10, 7, "happy"));
  }

  @Test
  public void segmentIsTrimmed_andBlankInsertsNothing() {
    assertEquals("Hi|", dictate("", 0, "  hi  "));
    DictationText.Insertion blank = DictationText.insert("abc", 1, 1, "   ");
    assertEquals("", blank.text);
    assertEquals("abc", blank.applyTo("abc"));
    assertEquals(1, blank.cursor);
  }

  @Test
  public void outOfRangeCursor_isClamped() {
    assertEquals("abc def|", dictate("abc", 99, "def"));
  }

  @Test
  public void alreadyCapitalOrNonLetter_unchanged() {
    assertEquals("Monday|", dictate("", 0, "Monday"));
    assertEquals("3 apples|", dictate("", 0, "3 apples"));
  }

  @Test
  public void startsSentence_cases() {
    assertTrue(DictationText.startsSentence("", 0));
    assertTrue(DictationText.startsSentence("   ", 3));
    assertTrue(DictationText.startsSentence("Done… ", 6));
    assertFalse(DictationText.startsSentence("word ", 5));
    assertFalse(DictationText.startsSentence("(aside) ", 8));
  }
}
