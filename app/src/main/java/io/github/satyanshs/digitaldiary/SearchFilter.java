package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * Optional filters of a search ({@link DiaryRepository#search}), immutable. {@link #NONE} matches
 * everything; derive others with the {@code with...} methods, e.g.
 * {@code SearchFilter.NONE.withFavoritesOnly(true).withYear(2024)}.
 */
public final class SearchFilter {
  /** No filtering. */
  public static final SearchFilter NONE = new SearchFilter(false, null, null);

  /** Only starred entries. */
  public final boolean favoritesOnly;
  /** Only entries with this mood (1-5), or null for any mood (including none). */
  @Nullable public final Integer mood;
  /** Only entries dated in this year, or null for any year. */
  @Nullable public final Integer year;

  private SearchFilter(boolean favoritesOnly, @Nullable Integer mood, @Nullable Integer year) {
    this.favoritesOnly = favoritesOnly;
    this.mood = mood;
    this.year = year;
  }

  @NonNull
  public SearchFilter withFavoritesOnly(boolean favoritesOnly) {
    return new SearchFilter(favoritesOnly, mood, year);
  }

  /** @param mood 1-5, or null for any */
  @NonNull
  public SearchFilter withMood(@Nullable Integer mood) {
    return new SearchFilter(favoritesOnly, mood, year);
  }

  /** @param year a year, or null for any */
  @NonNull
  public SearchFilter withYear(@Nullable Integer year) {
    return new SearchFilter(favoritesOnly, mood, year);
  }

  /** @return true if no filter is set. */
  public boolean isEmpty() {
    return !favoritesOnly && mood == null && year == null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof SearchFilter)) return false;
    SearchFilter that = (SearchFilter) o;
    return favoritesOnly == that.favoritesOnly && Objects.equals(mood, that.mood)
        && Objects.equals(year, that.year);
  }

  @Override
  public int hashCode() {
    return Objects.hash(favoritesOnly, mood, year);
  }
}
