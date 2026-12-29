package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.Calendar;

/**
 * Dates as one whole number, year month day: 20261230. Months are 0-based in the parameters, as
 * everywhere in the app, and 1-based inside the number. Such numbers sort by date and also work
 * for impossible dates that old versions could store (31 February), which stay in their month.
 */
public final class Days {

  private Days() {}

  public static int number(int year, int month, int day) {
    return year * 10000 + (month + 1) * 100 + day;
  }

  public static int year(int number) {
    return number / 10000;
  }

  /** 0-based month. */
  public static int month(int number) {
    return number / 100 % 100 - 1;
  }

  public static int day(int number) {
    return number % 100;
  }

  /** The number of an epoch day (see {@link CalendarGrid#epochDay}). */
  public static int fromEpochDay(long epochDay) {
    int[] date = DateLabels.fromUtcMillis(epochDay * 24 * 60 * 60 * 1000);
    return number(date[0], date[1], date[2]);
  }

  public static long toEpochDay(int number) {
    return CalendarGrid.epochDay(year(number), month(number), day(number));
  }

  public static boolean isRealDate(int number) {
    return CalendarGrid.isValidDate(year(number), month(number), day(number));
  }

  /** First number of a month. */
  public static int monthStart(int year, int month) {
    return number(year, month, 1);
  }

  /** Last number of a month: always the 31st, so impossible dates are inside too. */
  public static int monthEnd(int year, int month) {
    return number(year, month, 31);
  }

  public static int today() {
    return of(Calendar.getInstance());
  }

  public static int of(@NonNull Calendar calendar) {
    return number(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH));
  }
}
