package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Local (JVM) tests for {@link SearchQuery} and {@link SearchFilter}. */
public class SearchQueryTest {

  @Test
  public void plainTextIsUnchanged() {
    assertEquals("hello world", SearchQuery.escapeLike("hello world"));
  }

  @Test
  public void wildcardsAndEscapeAreEscaped() {
    assertEquals("100\\%", SearchQuery.escapeLike("100%"));
    assertEquals("a\\_b", SearchQuery.escapeLike("a_b"));
    assertEquals("c:\\\\dir", SearchQuery.escapeLike("c:\\dir"));
    assertEquals("\\%\\_\\\\", SearchQuery.escapeLike("%_\\"));
  }

  @Test
  public void emptyStringStaysEmpty() {
    assertEquals("", SearchQuery.escapeLike(""));
  }

  @Test
  public void containsPatternWrapsTrimmedEscapedQuery() {
    assertEquals("%50\\% off%", SearchQuery.containsPattern("  50% off "));
    assertEquals("%#trip%", SearchQuery.containsPattern("#trip"));
  }

  @Test
  public void blankQueryMatchesEverything() {
    assertEquals("%", SearchQuery.containsPattern(null));
    assertEquals("%", SearchQuery.containsPattern(""));
    assertEquals("%", SearchQuery.containsPattern("   "));
  }

  @Test
  public void filterBuildersAreImmutable() {
    SearchFilter f = SearchFilter.NONE.withFavoritesOnly(true).withMood(3).withYear(2024);
    assertTrue(SearchFilter.NONE.isEmpty());
    assertFalse(f.isEmpty());
    assertTrue(f.favoritesOnly);
    assertEquals(Integer.valueOf(3), f.mood);
    assertEquals(Integer.valueOf(2024), f.year);
    assertEquals(f, SearchFilter.NONE.withYear(2024).withMood(3).withFavoritesOnly(true));
    assertEquals(SearchFilter.NONE, f.withFavoritesOnly(false).withMood(null).withYear(null));
  }
}
