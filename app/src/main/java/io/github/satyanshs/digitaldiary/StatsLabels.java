package io.github.satyanshs.digitaldiary;

import android.content.res.Resources;

import androidx.annotation.NonNull;

import java.util.Locale;

/** The dates of the statistics screen in words. Dates are {@link Days#number}. */
final class StatsLabels {

  private final Resources mResources;
  private final Locale mLocale = Locale.getDefault();

  StatsLabels(@NonNull Resources resources) {
    mResources = resources;
  }

  /** "20 Dec 2026"; only the month for an impossible date. */
  @NonNull
  String date(int number) {
    return Days.isRealDate(number)
        ? DateLabels.shortDate(Days.year(number), Days.month(number), Days.day(number), mLocale)
        : month(number);
  }

  @NonNull
  private String month(int number) {
    return DateLabels.monthYear(Days.month(number), Days.year(number), mLocale);
  }

  @NonNull
  private String range(int from, int to) {
    return from == to ? date(from) : mResources.getString(R.string.stats_range, date(from), date(to));
  }

  @NonNull
  private String soFar(@NonNull String label, boolean running) {
    return running ? mResources.getString(R.string.stats_so_far, label) : label;
  }

  /** The heading: "2026 so far", "March 2026", "Since 3 Mar 2021". */
  @NonNull
  String period(@NonNull StatsPeriod period, int firstEntry) {
    switch (period.kind) {
      case MONTH:
        return soFar(month(period.from), period.isRunning());
      case YEAR:
        return soFar(String.valueOf(Days.year(period.from)), period.isRunning());
      case ALL:
        return firstEntry == 0 ? mResources.getString(R.string.stats_all)
            : mResources.getString(R.string.stats_since, date(firstEntry));
      default:
        return soFar(range(period.from, period.end), period.isRunning());
    }
  }

  /** Short name under the bar of a step: "Tue", "14", "Mar" or "2026". */
  @NonNull
  String shortStep(@NonNull StatsStep step, @NonNull StatsPeriod period) {
    int year = Days.year(step.from), month = Days.month(step.from), day = Days.day(step.from);
    switch (step.unit) {
      case DAY:
        return period.kind == StatsPeriod.Kind.WEEK
            ? DateLabels.shortWeekday(year, month, day, mLocale)
            : String.format(mLocale, "%d", day);
      case MONTH:
        return DateLabels.shortMonth(month, mLocale);
      default:
        return String.valueOf(year);
    }
  }

  /** "Tue, 14 Mar 2026", "March 2026" or "2026", "so far" if today is in it. */
  @NonNull
  String step(@NonNull StatsStep step, int today) {
    int year = Days.year(step.from), month = Days.month(step.from);
    boolean running = step.from <= today && today <= step.to;
    switch (step.unit) {
      case DAY:
        return DateLabels.mediumDate(year, month, Days.day(step.from), mLocale);
      case MONTH:
        return soFar(month(step.from), running);
      default:
        return soFar(String.valueOf(year), running);
    }
  }

  /** What a bar of "Year by year" stands for: "2026", "March 2026" or its dates. */
  @NonNull
  String year(@NonNull DiaryStats.YearCount year, @NonNull StatsPeriod period) {
    String label;
    if (period.comparesWholeYears()) label = String.valueOf(year.year);
    else if (period.kind == StatsPeriod.Kind.MONTH) label = month(year.from);
    else label = range(year.from, year.to);
    return soFar(label, year.running);
  }

  /** The days of a silence: "Mon to Wed" in a week, else "3 March to 13 March". */
  @NonNull
  String days(@NonNull DayRun run, @NonNull StatsPeriod period) {
    String from = day(Days.fromEpochDay(run.from), period);
    String to = day(Days.fromEpochDay(run.to), period);
    return run.days() == 1 ? from : mResources.getString(R.string.stats_from_to, from, to);
  }

  @NonNull
  private String day(int number, @NonNull StatsPeriod period) {
    int year = Days.year(number), month = Days.month(number), day = Days.day(number);
    switch (period.kind) {
      case WEEK:
        return DateLabels.shortWeekday(year, month, day, mLocale);
      case MONTH:
      case YEAR:
        return DateLabels.dayMonth(year, month, day, mLocale);
      default:
        return DateLabels.shortDate(year, month, day, mLocale);
    }
  }

  /** "11 days". */
  @NonNull
  String count(int days) {
    return mResources.getQuantityString(R.plurals.stats_days, days, days);
  }
}
