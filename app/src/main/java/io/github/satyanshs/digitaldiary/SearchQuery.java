package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Turns the user's search text into an SQL {@code LIKE} pattern for
 * {@link DiaryEntryDAO#search}. Plain Java (JVM tests in {@code SearchQueryTest}).
 *
 * <p>The query uses {@code LIKE ? ESCAPE '\'}, so the wildcards {@code %} and {@code _} and the
 * escape character {@code \} typed by the user are escaped and match literally. SQLite's
 * {@code LIKE} is case-insensitive for ASCII letters only (e.g. "É" does not match "é").
 */
public final class SearchQuery {
  /** Escape character used in the DAO's {@code ESCAPE '\'} clause. */
  public static final char ESCAPE = '\\';

  private SearchQuery() {}

  /** @return {@code text} with {@code \}, {@code %} and {@code _} escaped with {@link #ESCAPE}. */
  @NonNull
  public static String escapeLike(@NonNull String text) {
    StringBuilder sb = new StringBuilder(text.length() + 8);
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == ESCAPE || c == '%' || c == '_') sb.append(ESCAPE);
      sb.append(c);
    }
    return sb.toString();
  }

  /**
   * @return a "contains" pattern ({@code %escaped%}) for the trimmed query; a null or blank
   *     query gives {@code %}, which matches every entry (so filters alone can be used).
   */
  @NonNull
  public static String containsPattern(@Nullable String query) {
    String q = query == null ? "" : query.trim();
    if (q.isEmpty()) return "%";
    return "%" + escapeLike(q) + "%";
  }
}
