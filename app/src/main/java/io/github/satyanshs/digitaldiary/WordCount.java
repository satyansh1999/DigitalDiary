package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Counts the words of an entry (editor and entry view) and estimates its reading time. Pure Java,
 * no Android types, so it is unit-tested on the JVM ({@code WordCountTest}).
 *
 * <p>Rules:
 * <ul>
 *   <li>A word is a run of letters, digits and combining marks (so Devanagari, Arabic or
 *       accented text written with combining accents counts correctly), plus the joiners
 *       {@code '} {@code ’} {@code -} {@code _} when they sit between two such characters
 *       ("don't", "well-known" and "snake_case" are one word each), and {@code . , :}
 *       between two digits ("3.5", "1,000", "10:30").</li>
 *   <li>Spaces, line breaks and punctuation separate words; any number of them counts once.
 *       Punctuation or symbols alone ("--", "…", "!!!") are not words.</li>
 *   <li>Scripts written without spaces (Chinese, Japanese kana and kanji) count one word per
 *       character, the usual convention for those languages. Korean Hangul uses spaces and is
 *       counted like Latin text.</li>
 * </ul>
 */
public final class WordCount {

  /** Average silent reading speed used for the estimate, words per minute. */
  public static final int WORDS_PER_MINUTE = 200;

  private WordCount() {}

  /** @return the number of words in {@code text} (0 for null or blank text). */
  public static int count(@Nullable CharSequence text) {
    return scan(text, null);
  }

  /** @return the words {@link #count} counts, in the order of the text. */
  @NonNull
  public static List<String> words(@Nullable CharSequence text) {
    List<String> words = new ArrayList<>();
    scan(text, words);
    return words;
  }

  /** Counts the words and, if {@code out} isn't null, adds each one to it. */
  private static int scan(@Nullable CharSequence text, @Nullable List<String> out) {
    if (text == null) return 0;
    int words = 0;
    int start = -1; // of the word we are in, or -1
    int length = text.length();
    int i = 0;
    int previous = -1;
    while (i < length) {
      int cp = Character.codePointAt(text, i);
      int next = i + Character.charCount(cp);
      if (isIdeographic(cp)) {
        if (start >= 0 && out != null) out.add(text.subSequence(start, i).toString());
        start = -1;
        words++;
        if (out != null) out.add(text.subSequence(i, next).toString());
      } else if (isWordChar(cp)) {
        if (start < 0) {
          words++;
          start = i;
        }
      } else if (start >= 0 && isJoiner(cp) && next < length
          && isWordChar(Character.codePointAt(text, next))
          && !isIdeographic(Character.codePointAt(text, next))) {
        // "don't", "well-known": stay inside the word.
      } else if (start >= 0 && isNumberSeparator(cp) && Character.isDigit(previous) && next < length
          && Character.isDigit(Character.codePointAt(text, next))) {
        // "3.5", "1,000", "10:30": one number.
      } else {
        if (start >= 0 && out != null) out.add(text.subSequence(start, i).toString());
        start = -1;
      }
      previous = cp;
      i = next;
    }
    if (start >= 0 && out != null) out.add(text.subSequence(start, length).toString());
    return words;
  }

  /**
   * @return estimated reading time in whole minutes, rounded up: 0 for no words, at least 1
   *         otherwise.
   */
  public static int readingMinutes(int words) {
    if (words <= 0) return 0;
    return (words + WORDS_PER_MINUTE - 1) / WORDS_PER_MINUTE;
  }

  /** Letters, digits and combining marks. */
  static boolean isWordChar(int cp) {
    if (Character.isLetterOrDigit(cp)) return true;
    int type = Character.getType(cp);
    return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
        || type == Character.ENCLOSING_MARK;
  }

  private static boolean isJoiner(int cp) {
    return cp == '\'' || cp == '\u2019' || cp == '-' || cp == '_';
  }

  private static boolean isNumberSeparator(int cp) {
    return cp == '.' || cp == ',' || cp == ':';
  }

  /** Characters of scripts written without spaces, counted one word each. */
  static boolean isIdeographic(int cp) {
    Character.UnicodeBlock block = Character.UnicodeBlock.of(cp);
    return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
        || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
        || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_B
        || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
        || block == Character.UnicodeBlock.HIRAGANA
        || block == Character.UnicodeBlock.KATAKANA;
  }
}
