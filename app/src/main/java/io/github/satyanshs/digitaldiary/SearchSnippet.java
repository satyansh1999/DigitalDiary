package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The text of one search result ({@link SearchFragment}) and where the match is in it, so the
 * screen can highlight it. Pure Java, JVM-tested in {@code SearchSnippetTest}.
 *
 * <p>Matching is case-insensitive per character ({@link String#regionMatches(boolean, int,
 * String, int, int)}), like the database search for ASCII text. When the first match lies deep
 * in the text, the snippet starts a little before it (at a word boundary) with a leading "…", so
 * the match is visible within the card's few lines. Line breaks become spaces.
 */
public final class SearchSnippet {
  /** Characters of context kept before a match that starts later than this. */
  static final int CONTEXT_BEFORE = 40;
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
    String needle = query == null ? "" : query.trim();
    int index = indexOfIgnoreCase(flat, needle);
    if (index < 0) return new SearchSnippet(flat, -1, -1);
    if (index <= CONTEXT_BEFORE) return new SearchSnippet(flat, index, index + needle.length());

    int start = index - CONTEXT_BEFORE;
    // Start after a space so the snippet doesn't open mid-word (if there is one close enough).
    int space = flat.indexOf(' ', start);
    if (space >= 0 && space < index) start = space + 1;
    String cut = ELLIPSIS + flat.substring(start);
    int offset = ELLIPSIS.length() - start;
    return new SearchSnippet(cut, index + offset, index + offset + needle.length());
  }

  /**
   * @return the index of the first case-insensitive occurrence of {@code needle} in
   *         {@code haystack}, or -1 (also for a blank needle)
   */
  public static int indexOfIgnoreCase(@Nullable String haystack, @Nullable String needle) {
    if (haystack == null || needle == null) return -1;
    String n = needle.trim();
    if (n.isEmpty()) return -1;
    for (int i = 0; i + n.length() <= haystack.length(); i++) {
      if (haystack.regionMatches(true, i, n, 0, n.length())) return i;
    }
    return -1;
  }
}
