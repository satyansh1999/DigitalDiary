package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.Calendar;

/**
 * The cells of one month of the calendar screen ({@link CalendarFragment}): seven columns,
 * starting on the locale's first day of the week, with blank cells before the 1st and after the
 * last day so that every row is full.
 *
 * <p>Pure Java (JVM-tested in {@code CalendarGridTest}). Dates use the proleptic Gregorian
 * calendar and the app's conventions: {@code month} is 0-based, weekdays are
 * {@link Calendar#SUNDAY}..{@link Calendar#SATURDAY} (1-7). The static helpers
 * {@link #epochDay}, {@link #dayOfWeek} and {@link #daysInMonth} are shared with the statistics
 * ({@link StreakCalculator}, {@link DiaryStats}).
 */
public final class CalendarGrid {
  /** Columns of the grid. */
  public static final int COLUMNS = 7;

  public final int year;
  /** 0-based month. */
  public final int month;
  /** First column's weekday ({@link Calendar#SUNDAY}..{@link Calendar#SATURDAY}). */
  public final int firstDayOfWeek;
  /** Blank cells before the 1st (0-6). */
  public final int leadingBlanks;
  /** Days in the month (28-31). */
  public final int daysInMonth;
  /** Rows needed (4-6). */
  public final int rows;

  private CalendarGrid(int year, int month, int firstDayOfWeek) {
    this.year = year;
    this.month = month;
    this.firstDayOfWeek = firstDayOfWeek;
    this.daysInMonth = daysInMonth(year, month);
    int firstWeekday = dayOfWeek(epochDay(year, month, 1));
    this.leadingBlanks = (int) floorMod(firstWeekday - firstDayOfWeek, COLUMNS);
    this.rows = (leadingBlanks + daysInMonth + COLUMNS - 1) / COLUMNS;
  }

  /**
   * @param month          0-based month
   * @param firstDayOfWeek e.g. {@code Calendar.getInstance().getFirstDayOfWeek()}
   */
  @NonNull
  public static CalendarGrid of(int year, int month, int firstDayOfWeek) {
    if (month < 0 || month > 11) throw new IllegalArgumentException("month " + month);
    if (firstDayOfWeek < Calendar.SUNDAY || firstDayOfWeek > Calendar.SATURDAY) {
      throw new IllegalArgumentException("firstDayOfWeek " + firstDayOfWeek);
    }
    return new CalendarGrid(year, month, firstDayOfWeek);
  }

  /** @return {@code rows * 7}. */
  public int cellCount() {
    return rows * COLUMNS;
  }

  /** @return the day (1-31) shown in cell {@code index} (row-major), or 0 for a blank cell. */
  public int dayAt(int index) {
    int day = index - leadingBlanks + 1;
    return day >= 1 && day <= daysInMonth ? day : 0;
  }

  /** @return the cell index of {@code day} (1-31). */
  public int cellOf(int day) {
    if (day < 1 || day > daysInMonth) throw new IllegalArgumentException("day " + day);
    return leadingBlanks + day - 1;
  }

  /** @return the weekdays of the seven columns, starting with {@link #firstDayOfWeek}. */
  @NonNull
  public int[] weekdayOrder() {
    return weekdayOrder(firstDayOfWeek);
  }

  /** @return the seven weekdays (1-7) starting with {@code firstDayOfWeek}. */
  @NonNull
  public static int[] weekdayOrder(int firstDayOfWeek) {
    int[] order = new int[COLUMNS];
    for (int i = 0; i < COLUMNS; i++) {
      order[i] = (firstDayOfWeek - 1 + i) % COLUMNS + 1;
    }
    return order;
  }

  // --- Date arithmetic (proleptic Gregorian) ---------------------------------------------------

  /** @return true for Gregorian leap years. */
  public static boolean isLeapYear(int year) {
    return (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;
  }

  /** @return the number of days of {@code month} (0-based) in {@code year}. */
  public static int daysInMonth(int year, int month) {
    switch (month) {
      case 1:
        return isLeapYear(year) ? 29 : 28;
      case 3: case 5: case 8: case 10:
        return 30;
      default:
        return 31;
    }
  }

  /** @return true if day/month/year is a real date (month 0-based). */
  public static boolean isValidDate(int year, int month, int day) {
    return month >= 0 && month <= 11 && day >= 1 && day <= daysInMonth(year, month);
  }

  /** @return days since 1970-01-01 (negative before), month 0-based. */
  public static long epochDay(int year, int month, int day) {
    // Howard Hinnant's days_from_civil.
    int m = month + 1;
    long y = year - (m <= 2 ? 1 : 0);
    long era = (y >= 0 ? y : y - 399) / 400;
    long yoe = y - era * 400;
    long doy = (153L * (m + (m > 2 ? -3 : 9)) + 2) / 5 + day - 1;
    long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    return era * 146097 + doe - 719468;
  }

  /** @return the weekday of {@code epochDay}, {@link Calendar#SUNDAY}..{@link Calendar#SATURDAY}. */
  public static int dayOfWeek(long epochDay) {
    // 1970-01-01 was a Thursday (Calendar.THURSDAY = 5).
    return (int) floorMod(epochDay + 4, 7) + 1;
  }

  /** {@code Math.floorMod} needs API 24; minSdk is 21. */
  private static long floorMod(long x, long y) {
    long r = x % y;
    return r < 0 ? r + y : r;
  }
}
