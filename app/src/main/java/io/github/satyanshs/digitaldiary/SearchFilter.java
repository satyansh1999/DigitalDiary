package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The filters of the search screen, which apply together ("and") and with the search text.
 * Immutable; the with… methods return a changed copy. {@link #encode} makes a text for navigation
 * arguments and saved state, which is how the month menu and Statistics open a filtered search.
 */
public final class SearchFilter {

  /** In {@link #moods}: entries without a mood. */
  public static final int NO_MOOD = 0;

  /** How {@link #tags} are meant. */
  public enum TagMode {
    /** At least one of the tags. */
    ANY,
    /** Every one of the tags. */
    ALL,
    /** Entries without any tag; {@link #tags} is empty. */
    NONE
  }

  public static final SearchFilter NONE = new SearchFilter(false, Collections.<Integer>emptyList(),
      null, null, Collections.<String>emptyList(), TagMode.ANY, null, null, null);

  public final boolean favoritesOnly;
  /** Moods 1 to 5 and {@link #NO_MOOD}, sorted; an entry needs one of them. Empty = any. */
  @NonNull public final List<Integer> moods;
  /** First and last date as {@link Days#number}, both included; null = open. */
  @Nullable public final Integer from;
  @Nullable public final Integer to;
  @NonNull public final List<String> tags;
  @NonNull public final TagMode tagMode;
  /** Calendar.SUNDAY to Calendar.SATURDAY, or null. Set only from Statistics. */
  @Nullable public final Integer weekday;
  /** A whole word the text must contain, folded ({@link TextFold}). Set only from Statistics. */
  @Nullable public final String word;
  /**
   * Only entries listed in this month, whatever their date is; null = any. Set only when a month
   * is saved as a file, so that the file has the same entries as the month's list.
   */
  @Nullable public final UUID folder;

  private SearchFilter(boolean favoritesOnly, @NonNull Collection<Integer> moods,
                       @Nullable Integer from, @Nullable Integer to,
                       @NonNull Collection<String> tags, @NonNull TagMode tagMode,
                       @Nullable Integer weekday, @Nullable String word,
                       @Nullable UUID folder) {
    this.favoritesOnly = favoritesOnly;
    this.moods = Collections.unmodifiableList(new ArrayList<>(new TreeSet<>(moods)));
    this.from = from;
    this.to = to;
    this.tagMode = tagMode;
    this.tags = tagMode == TagMode.NONE ? Collections.<String>emptyList()
        : Collections.unmodifiableList(Tags.distinct(tags));
    this.weekday = weekday;
    this.word = word == null || word.isEmpty() ? null : TextFold.fold(word);
    this.folder = folder;
  }

  @NonNull
  public SearchFilter withFavoritesOnly(boolean favoritesOnly) {
    return new SearchFilter(favoritesOnly, moods, from, to, tags, tagMode, weekday, word, folder);
  }

  @NonNull
  public SearchFilter withMoods(@NonNull Collection<Integer> moods) {
    return new SearchFilter(favoritesOnly, moods, from, to, tags, tagMode, weekday, word, folder);
  }

  /** Dates as {@link Days#number}; null = open at that end. */
  @NonNull
  public SearchFilter withDates(@Nullable Integer from, @Nullable Integer to) {
    return new SearchFilter(favoritesOnly, moods, from, to, tags, tagMode, weekday, word, folder);
  }

  @NonNull
  public SearchFilter withMonth(int year, int month) {
    return withDates(Days.monthStart(year, month), Days.monthEnd(year, month));
  }

  @NonNull
  public SearchFilter withYear(int year) {
    return withDates(Days.monthStart(year, 0), Days.monthEnd(year, 11));
  }

  @NonNull
  public SearchFilter withTags(@NonNull Collection<String> tags, @NonNull TagMode mode) {
    return new SearchFilter(favoritesOnly, moods, from, to, tags, mode, weekday, word, folder);
  }

  @NonNull
  public SearchFilter withWeekday(@Nullable Integer weekday) {
    return new SearchFilter(favoritesOnly, moods, from, to, tags, tagMode, weekday, word, folder);
  }

  @NonNull
  public SearchFilter withWord(@Nullable String word) {
    return new SearchFilter(favoritesOnly, moods, from, to, tags, tagMode, weekday, word, folder);
  }

  @NonNull
  public SearchFilter withFolder(@Nullable UUID folder) {
    return new SearchFilter(favoritesOnly, moods, from, to, tags, tagMode, weekday, word, folder);
  }

  public boolean hasDates() {
    return from != null || to != null;
  }

  public boolean hasTags() {
    return tagMode == TagMode.NONE || !tags.isEmpty();
  }

  public boolean isEmpty() {
    return !favoritesOnly && moods.isEmpty() && !hasDates() && !hasTags() && weekday == null
        && word == null && folder == null;
  }

  /** Whether {@code row} passes every filter. */
  public boolean matches(@NonNull EntryRow row) {
    if (favoritesOnly && !row.favorite) return false;
    if (!moods.isEmpty() && !moods.contains(row.mood == null ? NO_MOOD : row.mood)) return false;
    if (from != null && row.date() < from) return false;
    if (to != null && row.date() > to) return false;
    if (folder != null && !folder.equals(row.folder)) return false;
    if (tagMode == TagMode.NONE) {
      if (!row.allTags().isEmpty()) return false;
    } else if (!tags.isEmpty()) {
      int found = 0;
      for (String tag : tags) {
        if (row.tagKeys().contains(Tags.key(tag))) found++;
      }
      if (tagMode == TagMode.ALL ? found < tags.size() : found == 0) return false;
    }
    if (weekday != null && (!row.hasRealDate() || weekday
        != CalendarGrid.dayOfWeek(CalendarGrid.epochDay(row.year, row.month, row.day)))) {
      return false;
    }
    return word == null || WordCount.words(row.foldedText()).contains(word);
  }

  /** A text that {@link #decode} turns back into this filter. */
  @NonNull
  public String encode() {
    StringBuilder out = new StringBuilder();
    if (favoritesOnly) put(out, "fav", "1");
    for (int mood : moods) put(out, "mood", String.valueOf(mood));
    if (from != null) put(out, "from", String.valueOf(from));
    if (to != null) put(out, "to", String.valueOf(to));
    for (String tag : tags) put(out, "tag", tag);
    if (tagMode != TagMode.ANY) put(out, "tags", tagMode.name());
    if (weekday != null) put(out, "weekday", String.valueOf(weekday));
    if (word != null) put(out, "word", word);
    if (folder != null) put(out, "folder", folder.toString());
    return out.toString();
  }

  /** Reads {@link #encode}; anything it doesn't understand is left out. */
  @NonNull
  public static SearchFilter decode(@Nullable String encoded) {
    if (encoded == null || encoded.isEmpty()) return NONE;
    boolean favorites = false;
    List<Integer> moods = new ArrayList<>();
    List<String> tags = new ArrayList<>();
    TagMode mode = TagMode.ANY;
    Integer from = null, to = null, weekday = null;
    String word = null;
    UUID folder = null;
    for (String part : encoded.split("&")) {
      int equals = part.indexOf('=');
      if (equals < 0) continue;
      try {
        String value = URLDecoder.decode(part.substring(equals + 1), "UTF-8");
        switch (part.substring(0, equals)) {
          case "fav": favorites = true; break;
          case "mood": moods.add(Integer.valueOf(value)); break;
          case "from": from = Integer.valueOf(value); break;
          case "to": to = Integer.valueOf(value); break;
          case "tag": tags.add(value); break;
          case "tags": mode = TagMode.valueOf(value); break;
          case "weekday": weekday = Integer.valueOf(value); break;
          case "word": word = value; break;
          case "folder": folder = UUID.fromString(value); break;
          default: break;
        }
      } catch (UnsupportedEncodingException | IllegalArgumentException ignored) {
        // Not written by encode(); the other parts still count.
      }
    }
    return new SearchFilter(favorites, moods, from, to, tags, mode, weekday, word, folder);
  }

  private static void put(@NonNull StringBuilder out, @NonNull String key, @NonNull String value) {
    if (out.length() > 0) out.append('&');
    try {
      out.append(key).append('=').append(URLEncoder.encode(value, "UTF-8"));
    } catch (UnsupportedEncodingException e) {
      throw new AssertionError(e); // every platform has UTF-8
    }
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof SearchFilter && encode().equals(((SearchFilter) o).encode());
  }

  @Override
  public int hashCode() {
    return Objects.hash(encode());
  }
}
