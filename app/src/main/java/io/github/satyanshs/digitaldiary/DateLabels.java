package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Formats the dates shown in the UI and converts dates for {@code MaterialDatePicker}.
 *
 * <p>Pure Java (no Android classes), so it is unit-tested on the JVM ({@code DateLabelsTest}).
 * Callers pass {@link Locale#getDefault()}. Dates that combine several parts (full date,
 * month and year, day and month) are built from a <i>skeleton</i> (the fields wanted, e.g.
 * {@code "EEEEdMMMMy"}) that a {@link PatternSource} turns into the locale's own pattern: on
 * Android that is {@link AndroidDatePatterns} ({@code DateFormat.getBestDateTimePattern}), so a
 * US phone shows "Sunday, December 20, 2026" and a British one "Sunday, 20 December 2026". On the
 * JVM (tests) the {@link #FIXED} patterns are used. Single fields (month name, short weekday)
 * need no pattern choice.
 *
 * <p>Dates use the app's convention: {@code month} is <b>0-based</b> (0 = January, as in
 * {@link Calendar#MONTH} and {@link DiaryEntry#getMonth()}), {@code day} is 1-31 and
 * {@code year} is 1-9999. All calculations use UTC, so no time-zone or daylight-saving shift
 * can move a date to the previous/next day.
 */
public final class DateLabels {

  /** Turns a date skeleton into a pattern for {@link SimpleDateFormat} in a locale. */
  public interface PatternSource {
    @NonNull
    String bestPattern(@NonNull String skeleton, @NonNull Locale locale);
  }

  /** Skeletons of the combined labels. */
  static final String SKELETON_FULL = "EEEEdMMMMy";
  static final String SKELETON_MEDIUM = "EEEdMMMy";
  static final String SKELETON_SHORT = "dMMMy";
  static final String SKELETON_MONTH_YEAR = "MMMMy";
  static final String SKELETON_DAY_MONTH = "dMMMM";
  static final String SKELETON_WEEKDAY_DAY_MONTH = "EEEEdMMMM";

  /**
   * Fixed (British-style) patterns, used on the JVM and whenever the platform cannot provide
   * one. They are the patterns the app used before v5.
   */
  public static final PatternSource FIXED = new PatternSource() {
    private final Map<String, String> mPatterns = new HashMap<>();

    {
      mPatterns.put(SKELETON_FULL, "EEEE, d MMMM y");
      mPatterns.put(SKELETON_MEDIUM, "EEE, d MMM y");
      mPatterns.put(SKELETON_SHORT, "d MMM y");
      mPatterns.put(SKELETON_MONTH_YEAR, "LLLL y");
      mPatterns.put(SKELETON_DAY_MONTH, "d MMMM");
      mPatterns.put(SKELETON_WEEKDAY_DAY_MONTH, "EEEE d MMMM");
    }

    @NonNull
    @Override
    public String bestPattern(@NonNull String skeleton, @NonNull Locale locale) {
      String pattern = mPatterns.get(skeleton);
      return pattern != null ? pattern : skeleton;
    }
  };

  private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
  /** 1 January 2006 was a Sunday: weekday {@code w} is 2006-01-(w). */
  private static final int SUNDAY_YEAR = 2006;

  private static volatile PatternSource sPatterns = defaultSource();

  private DateLabels() {}

  /** Android (ART reports "Dalvik") uses the platform's patterns; plain JVMs use {@link #FIXED}. */
  private static PatternSource defaultSource() {
    return "Dalvik".equals(System.getProperty("java.vm.name"))
        ? new AndroidDatePatterns(FIXED) : FIXED;
  }

  /** Replaces the pattern source (tests). */
  @VisibleForTesting
  static void setPatternSource(@NonNull PatternSource source) {
    sPatterns = source;
  }

  /** Restores the default pattern source (tests). */
  @VisibleForTesting
  static void resetPatternSource() {
    sPatterns = defaultSource();
  }

  /** @return the month name and year, e.g. "March 2026" (home list, toolbar). */
  @NonNull
  public static String monthYear(int month, int year, @NonNull Locale locale) {
    return formatSkeleton(SKELETON_MONTH_YEAR, year, month, 1, locale);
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

  /**
   * @param weekday {@link Calendar#SUNDAY}..{@link Calendar#SATURDAY}
   * @return the short weekday name, e.g. "Tue" (calendar column headers)
   */
  @NonNull
  public static String shortWeekdayName(int weekday, @NonNull Locale locale) {
    return format("EEE", SUNDAY_YEAR, 0, weekday, locale);
  }

  /**
   * @param weekday {@link Calendar#SUNDAY}..{@link Calendar#SATURDAY}
   * @return the full weekday name, e.g. "Tuesday" (statistics)
   */
  @NonNull
  public static String weekdayName(int weekday, @NonNull Locale locale) {
    return format("EEEE", SUNDAY_YEAR, 0, weekday, locale);
  }

  /** @return e.g. "Sunday, 20 December 2026" (entry view). */
  @NonNull
  public static String fullDate(int year, int month, int day, @NonNull Locale locale) {
    return formatSkeleton(SKELETON_FULL, year, month, day, locale);
  }

  /** @return e.g. "Sun, 20 Dec 2026" (date button of the editor). */
  @NonNull
  public static String mediumDate(int year, int month, int day, @NonNull Locale locale) {
    return formatSkeleton(SKELETON_MEDIUM, year, month, day, locale);
  }

  /** @return e.g. "20 Dec 2026" (entry cards whose date lies outside their month). */
  @NonNull
  public static String shortDate(int year, int month, int day, @NonNull Locale locale) {
    return formatSkeleton(SKELETON_SHORT, year, month, day, locale);
  }

  /** @return e.g. "20 December" (calendar day sheet). */
  @NonNull
  public static String dayMonth(int year, int month, int day, @NonNull Locale locale) {
    return formatSkeleton(SKELETON_DAY_MONTH, year, month, day, locale);
  }

  /** @return e.g. "Sunday 20 December" (calendar day cells, for screen readers). */
  @NonNull
  public static String weekdayDayMonth(int year, int month, int day, @NonNull Locale locale) {
    return formatSkeleton(SKELETON_WEEKDAY_DAY_MONTH, year, month, day, locale);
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

  private static String formatSkeleton(String skeleton, int year, int month, int day, Locale locale) {
    try {
      return format(sPatterns.bestPattern(skeleton, locale), year, month, day, locale);
    } catch (IllegalArgumentException badPattern) {
      return format(FIXED.bestPattern(skeleton, locale), year, month, day, locale);
    }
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
