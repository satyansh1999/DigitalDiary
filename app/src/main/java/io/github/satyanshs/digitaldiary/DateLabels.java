package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Formats the dates shown in the UI and converts dates for {@code MaterialDatePicker}.
 *
 * <p>Pure Java (no Android classes), so it is unit-tested on the JVM ({@code DateLabelsTest}).
 * Callers pass {@link Locale#getDefault()}; month and weekday names are then localised, while the
 * order of the parts follows the fixed patterns below (e.g. "Sunday, 20 December 2026").
 *
 * <p>Dates use the app's convention: {@code month} is <b>0-based</b> (0 = January, as in
 * {@link Calendar#MONTH} and {@link DiaryEntry#getMonth()}), {@code day} is 1-31 and
 * {@code year} is 1-9999. All calculations use UTC, so no time-zone or daylight-saving shift
 * can move a date to the previous/next day.
 */
public final class DateLabels {

  private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

  private DateLabels() {}

  /** @return the stand-alone month name and year, e.g. "March 2026" (home list, toolbar). */
  @NonNull
  public static String monthYear(int month, int year, @NonNull Locale locale) {
    return format("LLLL y", year, month, 1, locale);
  }

  /** @return the full stand-alone month name, e.g. "March" (accessibility labels). */
  @NonNull
  public static String monthName(int month, @NonNull Locale locale) {
    return format("LLLL", 2000, month, 1, locale);
  }

  /** @return the short stand-alone month name, e.g. "Mar" (month sheet buttons). */
  @NonNull
  public static String shortMonth(int month, @NonNull Locale locale) {
    return format("LLL", 2000, month, 1, locale);
  }

  /**
   * @return the short month name in upper case without a trailing period, e.g. "MAR" (round
   *         badge on the home list).
   */
  @NonNull
  public static String monthBadge(int month, @NonNull Locale locale) {
    String name = shortMonth(month, locale);
    if (name.endsWith(".")) name = name.substring(0, name.length() - 1);
    return name.toUpperCase(locale);
  }

  /** @return the short weekday name, e.g. "Sun" (entry cards). */
  @NonNull
  public static String shortWeekday(int year, int month, int day, @NonNull Locale locale) {
    return format("EEE", year, month, day, locale);
  }

  /** @return e.g. "Sunday, 20 December 2026" (entry view). */
  @NonNull
  public static String fullDate(int year, int month, int day, @NonNull Locale locale) {
    return format("EEEE, d MMMM y", year, month, day, locale);
  }

  /** @return e.g. "Sun, 20 Dec 2026" (date button of the editor). */
  @NonNull
  public static String mediumDate(int year, int month, int day, @NonNull Locale locale) {
    return format("EEE, d MMM y", year, month, day, locale);
  }

  /** @return e.g. "20 Dec 2026" (entry cards whose date lies outside their month). */
  @NonNull
  public static String shortDate(int year, int month, int day, @NonNull Locale locale) {
    return format("d MMM y", year, month, day, locale);
  }

  /**
   * @return the date as UTC midnight in milliseconds: the selection format of
   *         {@code MaterialDatePicker}.
   */
  public static long toUtcMillis(int year, int month, int day) {
    return utcCalendar(year, month, day).getTimeInMillis();
  }

  /**
   * Inverse of {@link #toUtcMillis}: reads the date of a {@code MaterialDatePicker} selection.
   *
   * @return {@code {year, month (0-based), day}}
   */
  @NonNull
  public static int[] fromUtcMillis(long utcMillis) {
    Calendar calendar = new GregorianCalendar(UTC, Locale.ROOT);
    calendar.setTimeInMillis(utcMillis);
    return new int[]{calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH)};
  }

  /**
   * Date given to a new entry: today if today lies in the entry's month, otherwise the 1st of
   * that month.
   *
   * @return {@code {year, month (0-based), day}}
   */
  @NonNull
  public static int[] defaultEntryDate(int folderYear, int folderMonth,
                                       int todayYear, int todayMonth, int todayDay) {
    if (folderYear == todayYear && folderMonth == todayMonth) {
      return new int[]{todayYear, todayMonth, todayDay};
    }
    return new int[]{folderYear, folderMonth, 1};
  }

  private static String format(String pattern, int year, int month, int day, Locale locale) {
    SimpleDateFormat format = new SimpleDateFormat(pattern, locale);
    format.setTimeZone(UTC);
    return format.format(utcCalendar(year, month, day).getTime());
  }

  private static Calendar utcCalendar(int year, int month, int day) {
    Calendar calendar = new GregorianCalendar(UTC, Locale.ROOT);
    calendar.clear();
    calendar.set(year, month, day);
    return calendar;
  }
}
