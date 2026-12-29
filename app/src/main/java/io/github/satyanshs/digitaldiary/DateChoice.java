package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** One row of the Dates sheet of Search. Also recognises whole months and years in a filter. */
final class DateChoice {

  enum Kind { ANY, THIS_MONTH, THIS_YEAR, YEAR, OWN }

  @NonNull final Kind kind;
  final int year;
  /** 0-based; only for {@link Kind#THIS_MONTH}. */
  final int month;

  private DateChoice(@NonNull Kind kind, int year, int month) {
    this.kind = kind;
    this.year = year;
    this.month = month;
  }

  /**
   * Any time, this month, this year, the other years with entries, own dates.
   *
   * @param years with entries, in the order to show them
   * @param today as {@link Days#number}
   */
  @NonNull
  static List<DateChoice> all(@NonNull List<Integer> years, int today) {
    List<DateChoice> choices = new ArrayList<>();
    int thisYear = Days.year(today);
    choices.add(new DateChoice(Kind.ANY, 0, 0));
    choices.add(new DateChoice(Kind.THIS_MONTH, thisYear, Days.month(today)));
    choices.add(new DateChoice(Kind.THIS_YEAR, thisYear, 0));
    for (int year : years) {
      if (year != thisYear) choices.add(new DateChoice(Kind.YEAR, year, 0));
    }
    choices.add(new DateChoice(Kind.OWN, 0, 0));
    return choices;
  }

  /** Which of {@code choices} the filter has; own dates if none of the others. */
  @NonNull
  static DateChoice chosen(@NonNull List<DateChoice> choices, @NonNull SearchFilter filter) {
    for (DateChoice choice : choices) {
      if (choice.isIn(filter)) return choice;
    }
    return choices.get(choices.size() - 1);
  }

  private boolean isIn(@NonNull SearchFilter filter) {
    switch (kind) {
      case ANY:
        return !filter.hasDates();
      case THIS_MONTH:
        return isMonth(filter) && filter.from == Days.monthStart(year, month);
      case THIS_YEAR:
      case YEAR:
        return isYear(filter) && filter.from == Days.monthStart(year, 0);
      default:
        return false;
    }
  }

  /** The filter with these dates; unchanged for {@link Kind#OWN}, which has to be asked for. */
  @NonNull
  SearchFilter applyTo(@NonNull SearchFilter filter) {
    switch (kind) {
      case ANY:
        return filter.withDates(null, null);
      case THIS_MONTH:
        return filter.withMonth(year, month);
      case THIS_YEAR:
      case YEAR:
        return filter.withYear(year);
      default:
        return filter;
    }
  }

  /** Whether the dates are exactly one month. */
  static boolean isMonth(@NonNull SearchFilter filter) {
    return filter.from != null && filter.to != null && Days.day(filter.from) == 1
        && filter.from / 100 == filter.to / 100 && isMonthEnd(filter.to);
  }

  /** Whether the dates are exactly one year. */
  static boolean isYear(@NonNull SearchFilter filter) {
    return filter.from != null && filter.to != null
        && filter.from == Days.monthStart(Days.year(filter.from), 0)
        && filter.to == Days.monthEnd(Days.year(filter.from), 11);
  }

  /** {@link Days#monthEnd} is always the 31st, own dates end on the real last day. */
  private static boolean isMonthEnd(int date) {
    return Days.day(date) >= CalendarGrid.daysInMonth(Days.year(date), Days.month(date));
  }

  /** The date itself, or the last day of its month if it doesn't exist (the 31st of June). */
  @Nullable
  static Integer realDate(@Nullable Integer date) {
    if (date == null) return null;
    int last = CalendarGrid.daysInMonth(Days.year(date), Days.month(date));
    return Days.number(Days.year(date), Days.month(date), Math.min(Days.day(date), last));
  }
}
