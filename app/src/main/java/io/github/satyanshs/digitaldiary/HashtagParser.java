package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Finds the {@code #hashtags} of an entry (shown as chips in {@link DayViewFragment}; tapping one
 * searches for it). Pure Java, unit-tested on the JVM ({@code HashtagParserTest}).
 *
 * <p>Rules:
 * <ul>
 *   <li>A tag is {@code #} followed by letters, digits, combining marks or {@code _}, in any
 *       script ({@code #café}, {@code #दिल्ली}, {@code #東京}, {@code #year_2026}). It ends at
 *       the first other character, so trailing punctuation is not part of it
 *       ({@code "#trip!"} &rarr; {@code trip}).</li>
 *   <li>It must contain at least one letter: {@code #1} or {@code #2026} (numbers, list
 *       markers) are not tags.</li>
 *   <li>The {@code #} must start a word: {@code abc#def}, {@code C#}, {@code ##x} and URL
 *       fragments ({@code page/#top}, {@code &#38;}) are ignored.</li>
 *   <li>Tags longer than {@link #MAX_TAG_LENGTH} characters are ignored.</li>
 *   <li>The result has no duplicates, compared case-insensitively; the first spelling wins and
 *       the order of first appearance is kept.</li>
 * </ul>
 */
public final class HashtagParser {

  /** Longest tag (without {@code #}) that is recognised, in chars. */
  public static final int MAX_TAG_LENGTH = 50;

  private HashtagParser() {}

  /** @return the tags of {@code text} without the {@code #}, unique, in order of appearance. */
  @NonNull
  public static List<String> parse(@Nullable CharSequence text) {
    List<String> tags = new ArrayList<>();
    if (text == null) return tags;
    Set<String> seen = new HashSet<>();
    int length = text.length();
    int i = 0;
    while (i < length) {
      if (text.charAt(i) != '#' || !startsWord(text, i)) {
        i++;
        continue;
      }
      int start = i + 1;
      int end = start;
      boolean hasLetter = false;
      while (end < length) {
        int cp = Character.codePointAt(text, end);
        if (!isTagChar(cp)) break;
        if (Character.isLetter(cp)) hasLetter = true;
        end += Character.charCount(cp);
      }
      int tagLength = end - start;
      if (hasLetter && tagLength <= MAX_TAG_LENGTH) {
        String tag = text.subSequence(start, end).toString();
        if (seen.add(tag.toLowerCase(Locale.ROOT))) tags.add(tag);
      }
      i = Math.max(end, i + 1);
    }
    return tags;
  }

  /** @return {@code "#" + tag}, the search query for a tag. */
  @NonNull
  public static String query(@NonNull String tag) {
    return "#" + tag;
  }

  /** True if the {@code #} at {@code index} is at the start of the text or after a separator. */
  private static boolean startsWord(@NonNull CharSequence text, int index) {
    if (index == 0) return true;
    int before = Character.codePointBefore(text, index);
    return !isTagChar(before) && before != '#' && before != '/' && before != '&';
  }

  /** Letters, digits, combining marks and underscore, in any script. */
  static boolean isTagChar(int cp) {
    return cp == '_' || WordCount.isWordChar(cp);
  }
}
