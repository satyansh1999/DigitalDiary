package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The dates of what {@link TextExport} saves: the shortcuts, own dates, and what they are called
 * in the file and in its name. Pure Java, tested in {@code ExportPeriodTest}.
 *
 * <p>A month that is saved as it was opened is chosen by its list ({@link SearchFilter#folder}),
 * which can have entries dated outside it. As soon as dates are chosen, only the dates count.
 */
final class ExportPeriod {

  enum Shortcut { THIS_MONTH, LAST_3_MONTHS, THIS_YEAR, ALL }

  /** The first and last day shown in the sheet, as {@link Days#number}; both are included. */
  static final class Range {
    final int from;
    final int to;

    Range(int from, int to) {
      this.from = from;
      this.to = to;
    }
  }

  private ExportPeriod() {}

  /** The filter with the dates of a shortcut; what else it filters stays. */
  @NonNull
  static SearchFilter choose(@NonNull Shortcut shortcut, @NonNull SearchFilter filter, int today) {
    SearchFilter any = filter.withFolder(null).withDates(null, null);
    int year = Days.year(today), month = Days.month(today);
    switch (shortcut) {
      case THIS_MONTH:
        return any.withMonth(year, month);
      case LAST_3_MONTHS: // this one and the two before
        return any.withDates(month >= 2 ? Days.monthStart(year, month - 2)
            : Days.monthStart(year - 1, month + 10), Days.monthEnd(year, month));
      case THIS_YEAR:
        return any.withYear(year);
      default:
        return any;
    }
  }

  static boolean isChosen(@NonNull Shortcut shortcut, @NonNull SearchFilter filter, int today) {
    return filter.equals(choose(shortcut, filter, today));
  }

  /** The filter with own dates, both included. */
  @NonNull
  static SearchFilter own(@NonNull SearchFilter filter, int from, int to) {
    int year = Days.year(to), month = Days.month(to);
    // Up to the end of a month includes its impossible dates (31 February) of old versions.
    if (Days.day(to) >= CalendarGrid.daysInMonth(year, month)) to = Days.monthEnd(year, month);
    return filter.withFolder(null).withDates(from, to);
  }

  /**
   * The days to show for the filter. Where it is open, the dates of the first and last entry.
   *
   * @param folderMonth any day of the month of {@link SearchFilter#folder}, else ignored
   * @param found       what the filter finds, oldest first
   * @return null if it is open and finds nothing
   */
  @Nullable
  static Range range(@NonNull SearchFilter filter, int folderMonth, @NonNull List<EntryRow> found) {
    SearchFilter dates = filter.folder == null ? filter
        : filter.withMonth(Days.year(folderMonth), Days.month(folderMonth));
    if (found.isEmpty() && (dates.from == null || dates.to == null)) return null;
    Integer from = DateChoice.realDate(dates.from != null ? dates.from : (Integer) found.get(0).date());
    Integer to = DateChoice.realDate(dates.to != null ? dates.to
        : (Integer) found.get(found.size() - 1).date());
    return new Range(from, Math.max(from, to));
  }

  /** Whether more than dates choose the entries. */
  static boolean isSearch(@NonNull SearchFilter filter, @Nullable String query) {
    return !TextFold.fold(query).trim().isEmpty()
        || !filter.withFolder(null).withDates(null, null).isEmpty();
  }

  /** What was searched for, without dates: "travel". */
  @NonNull
  static String searchName(@NonNull SearchFilter filter, @Nullable String query,
                           @NonNull SearchChips.Texts texts, @NonNull Locale locale) {
    return SearchChips.resultName(query == null ? "" : query,
        filter.withFolder(null).withDates(null, null), texts, locale);
  }

  /**
   * For the name of the file: "November 2026", "2026", "5 Mar 2026 – 18 Apr 2026", "travel",
   * "travel, 2026"; "" for the whole diary.
   */
  @NonNull
  static String name(@NonNull SearchFilter filter, @Nullable String query, int folderMonth,
                     @NonNull SearchChips.Texts texts, @NonNull Locale locale) {
    String dates = "";
    if (filter.folder != null) {
      dates = DateLabels.monthYear(Days.month(folderMonth), Days.year(folderMonth), locale);
    } else if (filter.hasDates()) {
      dates = SearchChips.dates(filter, texts, locale);
    }
    if (!isSearch(filter, query)) return dates;
    String search = searchName(filter, query, texts, locale);
    return dates.isEmpty() ? search : texts.get(R.string.export_search_and_dates, search, dates);
  }

  /** Like {@link #name}, but always with dates: for the top of the text file and the page footers. */
  @NonNull
  static String heading(@NonNull SearchFilter filter, @Nullable String query, int folderMonth,
                        @NonNull Range range, @NonNull SearchChips.Texts texts,
                        @NonNull Locale locale) {
    return filter.folder != null || filter.from != null && filter.to != null
        ? name(filter, query, folderMonth, texts, locale)
        : name(own(filter, range.from, range.to), query, folderMonth, texts, locale);
  }
}
