package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Local (JVM) tests for {@link WordCount}. */
public class WordCountTest {

  @Test
  public void emptyAndBlankTextHaveNoWords() {
    assertEquals(0, WordCount.count(null));
    assertEquals(0, WordCount.count(""));
    assertEquals(0, WordCount.count("   \n\t  \n"));
  }

  @Test
  public void countsSimpleWords() {
    assertEquals(1, WordCount.count("hello"));
    assertEquals(4, WordCount.count("Woke early, took train."));
  }

  @Test
  public void multipleSpacesAndNewlinesCountOnce() {
    assertEquals(3, WordCount.count("  one   two\n\n\nthree  "));
    assertEquals(2, WordCount.count("one\r\n\ttwo"));
  }

  @Test
  public void punctuationAloneIsNotAWord() {
    assertEquals(2, WordCount.count("wait -- what?!"));
    assertEquals(0, WordCount.count("... !!! — …"));
    assertEquals(3, WordCount.count("a,b;c"));
  }

  @Test
  public void apostrophesAndHyphensInsideWordsJoin() {
    assertEquals(1, WordCount.count("don't"));
    assertEquals(1, WordCount.count("don’t"));
    assertEquals(1, WordCount.count("well-known"));
    assertEquals(1, WordCount.count("snake_case"));
    assertEquals(2, WordCount.count("'quoted' words"));
    assertEquals(2, WordCount.count("end- start"));
  }

  @Test
  public void numbersAreWords() {
    assertEquals(3, WordCount.count("walked 12 km"));
    assertEquals(1, WordCount.count("3.5"));
    assertEquals(1, WordCount.count("1,000"));
    assertEquals(3, WordCount.count("up at 10:30"));
    assertEquals(2, WordCount.count("one.two"));
    assertEquals(2, WordCount.count("ended 5."));
  }

  @Test
  public void accentedAndCombiningTextIsOneWordEach() {
    assertEquals(2, WordCount.count("café crème"));
    // "cafe" + combining acute accent.
    assertEquals(1, WordCount.count("café"));
  }

  @Test
  public void devanagariVowelSignsStayInsideTheWord() {
    // "नमस्ते दुनिया" (vowel signs and virama are combining marks).
    assertEquals(2, WordCount.count("नमस्ते दुनिया"));
  }

  @Test
  public void otherSpacedScriptsCountBySpaces() {
    assertEquals(2, WordCount.count("Привет мир"));
    assertEquals(2, WordCount.count("مرحبا بالعالم"));
    assertEquals(2, WordCount.count("안녕하세요 세계"));
  }

  @Test
  public void chineseAndJapaneseCountPerCharacter() {
    assertEquals(4, WordCount.count("今天很好"));
    assertEquals(5, WordCount.count("ひらがな、カ"));
    assertEquals(3, WordCount.count("I 爱 Tokyo"));
    assertEquals(3, WordCount.count("ok东京"));
  }

  @Test
  public void readingTimeRoundsUp() {
    assertEquals(0, WordCount.readingMinutes(0));
    assertEquals(1, WordCount.readingMinutes(1));
    assertEquals(1, WordCount.readingMinutes(200));
    assertEquals(2, WordCount.readingMinutes(201));
    assertEquals(5, WordCount.readingMinutes(1000));
  }
}
