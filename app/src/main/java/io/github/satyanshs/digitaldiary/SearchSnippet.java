package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The text of one search result ({@link SearchFragment}) and where the match is in it, so the
 * screen can highlight it. Pure Java, JVM-tested in {@code SearchSnippetTest}.
 *
 * <p>Case and accents are ignored, as in the search itself ({@link TextFold}). When the first match lies deep
 * in the text, the snippet starts a little before it (at a word boundary) with a leading "…", so
 * the match is visible within the card's few lines. Line breaks become spaces.
 */
public final class SearchSnippet {
  /** Characters of context kept before a match that starts later than this. */
  static final int CONTEXT_BEFORE = 40;
  /** Characters kept after the match, or from the start when nothing matches. */
  static final int MAX_LENGTH = 400;
  static final String ELLIPSIS = "…";

  /** Text to show. */
  @NonNull public final String text;
  /** Start of the highlighted match in {@link #text}, or -1 if none. */
  public final int matchStart;
  /** End (exclusive) of the highlighted match, or -1 if none. */
  public final int matchEnd;

  private SearchSnippet(@NonNull String text, int matchStart, int matchEnd) {
    this.text = text;
    this.matchStart = matchStart;
    this.matchEnd = matchEnd;
  }

  /** @return true if {@link #text} contains a match to highlight. */
  public boolean hasMatch() {
    return matchStart >= 0;
  }

  /**
   * @param text  e.g. {@link EntryPreview#preview}; null is treated as empty
   * @param query the search text; blank means no highlight
   */
  @NonNull
  public static SearchSnippet of(@Nullable String text, @Nullable String query) {
    String flat = text == null ? "" : text.replace('\n', ' ').replace('\r', ' ');
    String needle = TextFold.fold(query).trim();
    TextFold folded = needle.isEmpty() ? null : TextFold.of(flat);
    int found = folded == null ? -1 : folded.text.indexOf(needle);
    if (found < 0) return new SearchSnippet(cut(flat, 0, MAX_LENGTH), -1, -1);
    return around(flat, folded.originalIndex(found), folded.originalIndex(found + needle.length()));
  }

  /** As {@link #of}, but with the whole text, as titles are never cut. */
  @NonNull
  public static SearchSnippet whole(@NonNull String text, @Nullable String query) {
    String needle = TextFold.fold(query).trim();
    if (needle.isEmpty()) return new SearchSnippet(text, -1, -1);
    TextFold folded = TextFold.of(text);
    int found = folded.text.indexOf(needle);
    return found < 0 ? new SearchSnippet(text, -1, -1) : new SearchSnippet(text,
        folded.originalIndex(found), folded.originalIndex(found + needle.length()));
  }

  /** As {@link #of}, for a whole word ({@link SearchFilter#word}, already folded). */
  @NonNull
  public static SearchSnippet ofWord(@Nullable String text, @NonNull String word) {
    String flat = text == null ? "" : text.replace('\n', ' ').replace('\r', ' ');
    TextFold folded = TextFold.of(flat);
    for (int at = folded.text.indexOf(word); at >= 0; at = folded.text.indexOf(word, at + 1)) {
      int end = at + word.length();
      boolean starts = at == 0 || !WordCount.isWordChar(folded.text.codePointBefore(at));
      boolean ends = end == folded.text.length()
          || !WordCount.isWordChar(folded.text.codePointAt(end));
      if (starts && ends) return around(flat, folded.originalIndex(at), folded.originalIndex(end));
    }
    return new SearchSnippet(cut(flat, 0, MAX_LENGTH), -1, -1);
  }

  /** The text around the match from {@code index} to {@code end}. */
  @NonNull
  private static SearchSnippet around(@NonNull String flat, int index, int end) {
    if (index <= CONTEXT_BEFORE) {
      return new SearchSnippet(cut(flat, 0, end + MAX_LENGTH), index, end);
    }
    int start = index - CONTEXT_BEFORE;
    // Start after a space so the snippet doesn't open mid-word (if there is one close enough).
    int space = flat.indexOf(' ', start);
    if (space >= 0 && space < index) {
      start = space + 1;
    } else if (Character.isLowSurrogate(flat.charAt(start))) {
      start++;
    }
    int offset = ELLIPSIS.length() - start;
    return new SearchSnippet(ELLIPSIS + cut(flat, start, end + MAX_LENGTH), index + offset,
        end + offset);
  }

  @NonNull
  private static String cut(@NonNull String text, int start, int end) {
    if (end >= text.length()) return text.substring(start);
    return text.substring(start, Character.isLowSurrogate(text.charAt(end)) ? end - 1 : end)
        + ELLIPSIS;
  }
}
