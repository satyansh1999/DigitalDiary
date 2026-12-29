package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * One bar of the charts over time in Statistics: a day, a month or a year of the period, with the
 * entries in it. A step without entries has no average length, so the chart shows a gap there.
 */
public final class StatsStep {

  public enum Unit { DAY, MONTH, YEAR }

  /** The most recent years that a chart shows; more only occur with mistyped dates. */
  static final int MAX_YEARS = 100;
  private static final int MAX_OWN_DAYS = 31;

  @NonNull public final Unit unit;
  /** First and last date as {@link Days#number}, cut at the edges of the period. */
  public final int from;
  public final int to;
  public int entries;
  public long words;

  private StatsStep(@NonNull Unit unit, int from, int to) {
    this.unit = unit;
    this.from = from;
    this.to = to;
  }

  /** Words per entry, rounded; 0 without entries. */
  public int averageWords() {
    return entries == 0 ? 0 : (int) Math.round((double) words / entries);
  }

  /**
   * The empty steps of a period, in order. A running period has all its steps, also those to come.
   * Days for weeks and months, months for years. The whole diary has years, or months if it is
   * under two years old. Own dates have days up to 31 days, months up to two years, else years.
   *
   * @param firstEntry date of the first entry of the diary
   */
  @NonNull
  static List<StatsStep> of(@NonNull StatsPeriod period, int firstEntry) {
    int from = period.kind == StatsPeriod.Kind.ALL ? firstEntry : period.from;
    int end = period.end;
    List<StatsStep> steps = new ArrayList<>();
    switch (unitOf(period, from)) {
      case DAY:
        long last = StatsPeriod.lastRealDay(end);
        for (long day = Days.toEpochDay(from); day <= last; day++) {
          int number = Days.fromEpochDay(day);
          steps.add(new StatsStep(Unit.DAY, number, number));
        }
        break;
      case MONTH:
        int year = Days.year(from), month = Days.month(from);
        while (Days.monthStart(year, month) <= end) {
          steps.add(new StatsStep(Unit.MONTH, Math.max(from, Days.monthStart(year, month)),
              Math.min(end, Days.monthEnd(year, month))));
          if (++month > 11) {
            month = 0;
            year++;
          }
        }
        break;
      default:
        int lastYear = Days.year(end);
        for (int y = Math.max(Days.year(from), lastYear - MAX_YEARS + 1); y <= lastYear; y++) {
          steps.add(new StatsStep(Unit.YEAR, Math.max(from, Days.monthStart(y, 0)),
              Math.min(end, Days.monthEnd(y, 11))));
        }
    }
    return steps;
  }

  @NonNull
  private static Unit unitOf(@NonNull StatsPeriod period, int from) {
    boolean underTwoYears = period.end < StatsPeriod.plusYears(from, 2);
    switch (period.kind) {
      case WEEK:
      case MONTH:
        return Unit.DAY;
      case YEAR:
        return Unit.MONTH;
      case OWN:
        long days = Days.toEpochDay(period.end) - Days.toEpochDay(from) + 1;
        if (days <= MAX_OWN_DAYS) return Unit.DAY;
        return underTwoYears ? Unit.MONTH : Unit.YEAR;
      default:
        return underTwoYears ? Unit.MONTH : Unit.YEAR;
    }
  }

  /** Index of the step with {@code date} in it, or -1 (31 February has no day of its own). */
  static int indexOf(@NonNull List<StatsStep> steps, int date) {
    int low = 0, high = steps.size() - 1;
    while (low <= high) {
      int middle = (low + high) / 2;
      StatsStep step = steps.get(middle);
      if (date < step.from) high = middle - 1;
      else if (date > step.to) low = middle + 1;
      else return middle;
    }
    return -1;
  }
}
