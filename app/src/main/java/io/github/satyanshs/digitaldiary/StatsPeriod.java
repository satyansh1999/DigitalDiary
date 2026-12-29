package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

/**
 * The period that Statistics is about: a calendar week, month or year, the whole diary, or dates
 * of the user's own. Nothing after today counts, so a running period ends today. Pure Java,
 * tested in {@code StatsPeriodTest}.
 */
public final class StatsPeriod {

  public enum Kind { WEEK, MONTH, YEAR, ALL, OWN }

  @NonNull public final Kind kind;
  /** First date as {@link Days#number}; 0 for {@link Kind#ALL}, which begins with the first entry. */
  public final int from;
  /** Last date of the whole period, even if that is still to come; the 31st for months. */
  public final int end;
  /** Last date that counts: {@link #end}, or today while the period is running. */
  public final int to;
  public final int today;
  private final int mFirstDayOfWeek;

  private StatsPeriod(@NonNull Kind kind, int from, int end, int today, int firstDayOfWeek) {
    this.kind = kind;
    this.from = from;
    this.end = end;
    this.to = Math.min(end, today);
    this.today = today;
    mFirstDayOfWeek = firstDayOfWeek;
  }

  /**
   * The week, month or year with the date {@code day} in it, or the whole diary.
   *
   * @param day            {@link Days#number}; a date after today (or 0) means the present period
   * @param firstDayOfWeek Calendar.SUNDAY to Calendar.SATURDAY
   */
  @NonNull
  public static StatsPeriod of(@NonNull Kind kind, int day, int today, int firstDayOfWeek) {
    int date = day <= 0 || day > today ? today : day;
    int year = Days.year(date), month = Days.month(date);
    switch (kind) {
      case WEEK:
        long epochDay = Days.toEpochDay(date);
        int past = (CalendarGrid.dayOfWeek(epochDay) - firstDayOfWeek + 7) % 7;
        return new StatsPeriod(kind, Days.fromEpochDay(epochDay - past),
            Days.fromEpochDay(epochDay - past + 6), today, firstDayOfWeek);
      case MONTH:
        return new StatsPeriod(kind, Days.monthStart(year, month), Days.monthEnd(year, month),
            today, firstDayOfWeek);
      case YEAR:
        return new StatsPeriod(kind, Days.monthStart(year, 0), Days.monthEnd(year, 11), today,
            firstDayOfWeek);
      case ALL:
        return new StatsPeriod(kind, 0, today, today, firstDayOfWeek);
      default:
        throw new IllegalArgumentException("Own dates need two dates");
    }
  }

  /** The user's own dates, in either order, both included; cut at today. */
  @NonNull
  public static StatsPeriod own(int from, int to, int today, int firstDayOfWeek) {
    int last = Math.min(Math.max(from, to), today);
    return new StatsPeriod(Kind.OWN, Math.min(Math.min(from, to), last), last, today,
        firstDayOfWeek);
  }

  /** Whether the period can be moved with the arrows at all. */
  public boolean hasSteps() {
    return kind == Kind.WEEK || kind == Kind.MONTH || kind == Kind.YEAR;
  }

  public boolean hasNext() {
    return hasSteps() && end < today;
  }

  public boolean hasPrevious() {
    return hasSteps() && Days.year(from) > 1;
  }

  /** The next (+1) or previous (-1) week, month or year; this one if there is none. */
  @NonNull
  public StatsPeriod step(int delta) {
    if (delta > 0 ? !hasNext() : !hasPrevious()) return this;
    int year = Days.year(from), month = Days.month(from) + delta;
    int day;
    if (kind == Kind.WEEK) {
      day = Days.fromEpochDay(Days.toEpochDay(from) + 7L * delta);
    } else if (kind == Kind.YEAR) {
      day = Days.monthStart(year + delta, 0);
    } else if (month < 0) {
      day = Days.monthStart(year - 1, 11);
    } else {
      day = month > 11 ? Days.monthStart(year + 1, 0) : Days.monthStart(year, month);
    }
    return of(kind, day, today, mFirstDayOfWeek);
  }

  /** Whether today is in this week, month or year, which is then labelled "so far". */
  public boolean isRunning() {
    return hasSteps() && from <= today && today <= end;
  }

  /** Whether "Year by year" compares whole years: also for own dates of more than a year. */
  boolean comparesWholeYears() {
    return kind == Kind.YEAR || kind == Kind.ALL
        || (kind == Kind.OWN && to >= plusYears(from, 1));
  }

  /** The same date {@code years} later; can be an impossible 29 February. */
  static int plusYears(int number, int years) {
    return number + years * 10000;
  }

  /** The last real day up to {@code number} in its month: 28 or 29 February for 31 February. */
  static long lastRealDay(int number) {
    int year = Days.year(number), month = Days.month(number);
    return CalendarGrid.epochDay(year, month,
        Math.min(Days.day(number), CalendarGrid.daysInMonth(year, month)));
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof StatsPeriod && ((StatsPeriod) o).kind == kind
        && ((StatsPeriod) o).from == from && ((StatsPeriod) o).end == end
        && ((StatsPeriod) o).today == today;
  }

  @Override
  public int hashCode() {
    return kind.hashCode() * 31 + from * 7 + end;
  }
}
