package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/** How often the automatic backup runs. The keys are stored: never change them. */
enum BackupFrequency {
  DAILY("daily", R.string.auto_backup_daily),
  WEEKLY("weekly", R.string.auto_backup_weekly),
  MONTHLY("monthly", R.string.auto_backup_monthly);

  @NonNull final String key;
  @StringRes final int label;

  BackupFrequency(@NonNull String key, @StringRes int label) {
    this.key = key;
    this.label = label;
  }

  /** The frequency with this key, or weekly. */
  @NonNull
  static BackupFrequency fromKey(@Nullable String key) {
    for (BackupFrequency frequency : values()) {
      if (frequency.key.equals(key)) return frequency;
    }
    return WEEKLY;
  }

  /**
   * Counts in days, not hours. Otherwise a daily backup would be left out whenever the background
   * work runs a minute earlier than the day before.
   *
   * @param last the last successful backup in epoch millis, 0 if there is none
   */
  boolean isDue(long last, long now, @NonNull TimeZone zone) {
    if (last <= 0) return true;
    Calendar next = calendar(last, zone);
    long lastDay = Days.toEpochDay(Days.of(next));
    long today = Days.toEpochDay(Days.of(calendar(now, zone)));
    // In the future: the clock was changed, and waiting for that day could take years.
    if (lastDay > today) return true;
    switch (this) {
      case DAILY: return today >= lastDay + 1;
      case WEEKLY: return today >= lastDay + 7;
      default:
        next.add(Calendar.MONTH, 1); // from 31 January to the last day of February
        return today >= Days.toEpochDay(Days.of(next));
    }
  }

  @NonNull
  private static Calendar calendar(long millis, @NonNull TimeZone zone) {
    Calendar calendar = new GregorianCalendar(zone);
    calendar.setTimeInMillis(millis);
    return calendar;
  }
}
