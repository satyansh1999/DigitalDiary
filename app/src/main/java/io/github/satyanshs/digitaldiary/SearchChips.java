package io.github.satyanshs.digitaldiary;

import android.content.res.Resources;

import androidx.annotation.NonNull;
import androidx.annotation.PluralsRes;
import androidx.annotation.StringRes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The filter chips of Search: which ones there are, in which order, and what they say. A chip that
 * filters stands in front and shows its value.
 */
final class SearchChips {

  enum Chip {
    DATES(R.string.search_filter_dates),
    TAGS(R.string.search_filter_tags),
    MOOD(R.string.search_filter_mood),
    FAVOURITES(R.string.search_filter_favourites),
    /** Only set from Statistics. */
    WEEKDAY(R.string.search_filter_weekday),
    /** Only set from Statistics. */
    WORD(R.string.search_filter_word);

    @StringRes final int name;

    Chip(@StringRes int name) {
      this.name = name;
    }
  }

  /** Where the words come from; the app uses {@link #of(Resources)}. */
  interface Texts {
    @NonNull
    String get(@StringRes int text, Object... arguments);

    @NonNull
    String count(@PluralsRes int text, int count);
  }

  private SearchChips() {}

  @NonNull
  static Texts of(@NonNull Resources resources) {
    return new Texts() {
      @NonNull
      @Override
      public String get(int text, Object... arguments) {
        return resources.getString(text, arguments);
      }

      @NonNull
      @Override
      public String count(int text, int count) {
        return resources.getQuantityString(text, count, count);
      }
    };
  }

  /** The chips to show, those that filter first. */
  @NonNull
  static List<Chip> order(@NonNull SearchFilter filter, boolean diaryHasTags) {
    List<Chip> order = new ArrayList<>();
    for (Chip chip : Chip.values()) {
      if (isSet(chip, filter)) order.add(chip);
    }
    for (Chip chip : new Chip[]{Chip.DATES, Chip.TAGS, Chip.MOOD, Chip.FAVOURITES}) {
      if (!isSet(chip, filter) && (chip != Chip.TAGS || diaryHasTags)) order.add(chip);
    }
    return order;
  }

  static boolean isSet(@NonNull Chip chip, @NonNull SearchFilter filter) {
    switch (chip) {
      case DATES: return filter.hasDates();
      case TAGS: return filter.hasTags();
      case MOOD: return !filter.moods.isEmpty();
      case FAVOURITES: return filter.favoritesOnly;
      case WEEKDAY: return filter.weekday != null;
      default: return filter.word != null;
    }
  }

  /** The filter without what this chip stands for. */
  @NonNull
  static SearchFilter without(@NonNull Chip chip, @NonNull SearchFilter filter) {
    switch (chip) {
      case DATES: return filter.withDates(null, null);
      case TAGS:
        return filter.withTags(Collections.<String>emptyList(), SearchFilter.TagMode.ANY);
      case MOOD: return filter.withMoods(Collections.<Integer>emptyList());
      case FAVOURITES: return filter.withFavoritesOnly(false);
      case WEEKDAY: return filter.withWeekday(null);
      default: return filter.withWord(null);
    }
  }

  /** What the chip says: its value if it filters ("2025", "2 tags", "Good"), else its name. */
  @NonNull
  static String label(@NonNull Chip chip, @NonNull SearchFilter filter, @NonNull Texts texts,
                      @NonNull Locale locale) {
    if (!isSet(chip, filter)) return texts.get(chip.name);
    switch (chip) {
      case DATES:
        return dates(filter, texts, locale);
      case TAGS:
        if (filter.tagMode == SearchFilter.TagMode.NONE) return texts.get(R.string.search_tags_none);
        return filter.tags.size() == 1 ? filter.tags.get(0)
            : texts.count(R.plurals.tags_chip_description, filter.tags.size());
      case MOOD:
        return filter.moods.size() == 1 ? mood(filter.moods.get(0), texts)
            : texts.count(R.plurals.search_mood_count, filter.moods.size());
      case WEEKDAY:
        return texts.get(R.string.search_weekday_value,
            DateLabels.weekdayName(filter.weekday, locale));
      case WORD:
        return texts.get(R.string.search_word_value, filter.word);
      default:
        return texts.get(chip.name);
    }
  }

  /** All values of a chip that filters, for TalkBack: "travel, family". */
  @NonNull
  static String spokenValue(@NonNull Chip chip, @NonNull SearchFilter filter, @NonNull Texts texts,
                            @NonNull Locale locale) {
    List<String> values = new ArrayList<>();
    if (chip == Chip.TAGS) {
      values.addAll(filter.tags);
    } else if (chip == Chip.MOOD) {
      for (int mood : filter.moods) values.add(mood(mood, texts));
    }
    if (values.isEmpty()) return label(chip, filter, texts, locale);
    return join(values);
  }

  /** "2025", "March 2026", "3 Dec 2026", "3 Dec 2026 – 7 Jan 2027"; the filter must have dates. */
  @NonNull
  static String dates(@NonNull SearchFilter filter, @NonNull Texts texts, @NonNull Locale locale) {
    Integer from = DateChoice.realDate(filter.from);
    Integer to = DateChoice.realDate(filter.to);
    if (from == null || to == null) {
      return from != null ? texts.get(R.string.search_dates_from, date(from, locale))
          : texts.get(R.string.search_dates_until, to == null ? "" : date(to, locale));
    }
    if (DateChoice.isYear(filter)) return String.valueOf(Days.year(from));
    if (DateChoice.isMonth(filter)) {
      return DateLabels.monthYear(Days.month(from), Days.year(from), locale);
    }
    return from.equals(to) ? date(from, locale)
        : texts.get(R.string.search_dates_between, date(from, locale), date(to, locale));
  }

  @NonNull
  static String mood(int mood, @NonNull Texts texts) {
    return texts.get(mood == SearchFilter.NO_MOOD ? R.string.search_no_mood
        : MoodPicker.labelFor(mood));
  }

  /**
   * A short name for what is found, used for saving it to a file: the search text, else the only
   * filter ("travel", "2025"), else "Search".
   */
  @NonNull
  static String resultName(@NonNull String query, @NonNull SearchFilter filter,
                           @NonNull Texts texts, @NonNull Locale locale) {
    if (!query.trim().isEmpty()) return query.trim();
    Chip only = null;
    for (Chip chip : Chip.values()) {
      if (!isSet(chip, filter)) continue;
      if (only != null) return texts.get(R.string.title_search);
      only = chip;
    }
    if (only == null) return texts.get(R.string.title_search);
    return only == Chip.WORD && filter.word != null ? filter.word
        : label(only, filter, texts, locale);
  }

  @NonNull
  static String join(@NonNull List<String> values) {
    StringBuilder joined = new StringBuilder();
    for (String value : values) {
      if (joined.length() > 0) joined.append(", ");
      joined.append(value);
    }
    return joined.toString();
  }

  @NonNull
  private static String date(int date, @NonNull Locale locale) {
    return DateLabels.shortDate(Days.year(date), Days.month(date), Days.day(date), locale);
  }
}
