package io.github.satyanshs.digitaldiary;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Daily writing reminder (v5.1): an ordinary notification, once a day at a time the user picks,
 * that asks them to write. Off by default; set up in Settings > Reminders.
 *
 * <ul>
 *   <li><b>Settings</b> (default SharedPreferences): {@link #KEY_ENABLED} (boolean, default
 *       false), {@link #KEY_MINUTE_OF_DAY} (int minutes after midnight, default 21:00) and
 *       {@link #KEY_SKIP_IF_WRITTEN} (boolean, default true: no reminder on a day that already
 *       has an entry dated today).</li>
 *   <li><b>Scheduling.</b> One {@link AlarmManager} alarm for the next occurrence
 *       ({@link #nextTriggerAt}), exact and allowed in Doze. Exact alarms need
 *       {@code USE_EXACT_ALARM} (Android 13+, granted at install) or {@code SCHEDULE_EXACT_ALARM}
 *       (Android 12, granted by default but revocable); without them it falls back to an inexact
 *       alarm, which Android may deliver up to an hour late for a time a day away.
 *       {@link WritingReminderReceiver} shows the notification and arms the next day's alarm. Alarms do not survive a reboot or a force stop, so
 *       {@link WritingReminderRescheduler} re-arms on boot, clock and time-zone changes and app
 *       updates, and {@link DiaryApplication} on every app start.</li>
 *   <li><b>Privacy.</b> The notification is generic and never contains diary text. Tapping it
 *       opens {@link LockScreenActivity}, and after the PIN today's entry
 *       ({@link AppLock#requestWrite}). Android shows
 *       the app's real name in the notification header even when a disguised icon is chosen;
 *       Settings says so.</li>
 * </ul>
 *
 * <p>The time arithmetic is plain Java and tested in {@code WritingReminderTest}.
 */
public final class WritingReminder {

  public static final String KEY_ENABLED = "writing_reminder_enabled";
  public static final String KEY_MINUTE_OF_DAY = "writing_reminder_minute_of_day";
  public static final String KEY_SKIP_IF_WRITTEN = "writing_reminder_skip_if_written";

  /** Default reminder time: 21:00. */
  public static final int DEFAULT_MINUTE_OF_DAY = 21 * 60;
  static final int MINUTES_PER_DAY = 24 * 60;

  static final String CHANNEL_ID = "writing_reminder";
  static final int NOTIFICATION_ID = 1001;
  static final String ACTION_REMIND = "io.github.satyanshs.digitaldiary.action.WRITING_REMINDER";
  private static final String ACTION_WRITE_TODAY =
      "io.github.satyanshs.digitaldiary.action.WRITE_TODAY";
  private static final int REQUEST_ALARM = 1;
  private static final int REQUEST_OPEN = 2;

  private WritingReminder() {}

  // --- Pure logic --------------------------------------------------------------------------------

  /**
   * @param nowMillis   current time, epoch millis
   * @param minuteOfDay reminder time in minutes after local midnight, 0..1439
   * @param zone        the device's time zone
   * @return the first moment strictly after {@code nowMillis} whose local wall-clock time is
   *     {@code minuteOfDay}. On a day when that time does not exist (clocks jump forward over it)
   *     it falls just after the jump, as {@link Calendar} normalises it.
   */
  static long nextTriggerAt(long nowMillis, int minuteOfDay, @NonNull TimeZone zone) {
    int minutes = clampMinuteOfDay(minuteOfDay);
    Calendar c = Calendar.getInstance(zone);
    c.setTimeInMillis(nowMillis);
    int year = c.get(Calendar.YEAR);
    int month = c.get(Calendar.MONTH);
    int day = c.get(Calendar.DAY_OF_MONTH);
    for (int i = 0; i < 3; i++) {
      Calendar t = Calendar.getInstance(zone);
      t.clear();
      t.set(year, month, day, minutes / 60, minutes % 60, 0);
      t.add(Calendar.DAY_OF_MONTH, i);
      // Re-set the wall-clock time: add() keeps the instant's offset across a DST change.
      t.set(Calendar.HOUR_OF_DAY, minutes / 60);
      t.set(Calendar.MINUTE, minutes % 60);
      long at = t.getTimeInMillis();
      if (at > nowMillis) return at;
    }
    // Unreachable for real clocks; stay safe.
    return nowMillis + MINUTES_PER_DAY * 60_000L;
  }

  /** @return {@code minuteOfDay} if it is a valid time of day, else the default (21:00). */
  static int clampMinuteOfDay(int minuteOfDay) {
    return minuteOfDay >= 0 && minuteOfDay < MINUTES_PER_DAY ? minuteOfDay : DEFAULT_MINUTE_OF_DAY;
  }

  /** @return the stored value as minutes of the day; tolerant of a String or a missing value. */
  static int minuteOfDayFrom(@Nullable Object stored) {
    if (stored instanceof Integer) return clampMinuteOfDay((Integer) stored);
    if (stored instanceof Long) return clampMinuteOfDay((int) (long) (Long) stored);
    if (stored instanceof String) {
      try {
        return clampMinuteOfDay(Integer.parseInt(((String) stored).trim()));
      } catch (NumberFormatException e) {
        return DEFAULT_MINUTE_OF_DAY;
      }
    }
    return DEFAULT_MINUTE_OF_DAY;
  }

  // --- Settings ----------------------------------------------------------------------------------

  @NonNull
  private static SharedPreferences prefs(@NonNull Context context) {
    return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
  }

  public static boolean isEnabled(@NonNull Context context) {
    Object v = prefs(context).getAll().get(KEY_ENABLED);
    return v instanceof Boolean && (Boolean) v;
  }

  public static int getMinuteOfDay(@NonNull Context context) {
    return minuteOfDayFrom(prefs(context).getAll().get(KEY_MINUTE_OF_DAY));
  }

  public static void setMinuteOfDay(@NonNull Context context, int minuteOfDay) {
    prefs(context).edit().putInt(KEY_MINUTE_OF_DAY, clampMinuteOfDay(minuteOfDay)).apply();
  }

  public static boolean isSkipIfWritten(@NonNull Context context) {
    Object v = prefs(context).getAll().get(KEY_SKIP_IF_WRITTEN);
    return !(v instanceof Boolean) || (Boolean) v;
  }

  // --- Scheduling --------------------------------------------------------------------------------

  /** Arms the next alarm if the reminder is on, otherwise cancels any pending one. */
  public static void reschedule(@NonNull Context context) {
    if (isEnabled(context)) {
      schedule(context, getMinuteOfDay(context));
    } else {
      cancel(context);
    }
  }

  /** Arms (or replaces) the alarm for the next {@code minuteOfDay}. */
  public static void schedule(@NonNull Context context, int minuteOfDay) {
    AlarmManager alarms = ContextCompat.getSystemService(context, AlarmManager.class);
    if (alarms == null) return;
    long at = nextTriggerAt(System.currentTimeMillis(), minuteOfDay, TimeZone.getDefault());
    PendingIntent pi = alarmIntent(context);
    boolean exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms();
    try {
      if (exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
      } else if (exact) {
        alarms.setExact(AlarmManager.RTC_WAKEUP, at, pi);
      } else {
        setInexact(alarms, at, pi);
      }
    } catch (SecurityException e) {
      // Exact alarms were revoked between the check and the call.
      setInexact(alarms, at, pi);
    }
  }

  /** Inexact but still delivered in Doze (Android 6+); may be late by up to an hour. */
  private static void setInexact(@NonNull AlarmManager alarms, long at, @NonNull PendingIntent pi) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    } else {
      alarms.set(AlarmManager.RTC_WAKEUP, at, pi);
    }
  }

  /** Cancels the pending alarm and removes a reminder that is showing. */
  public static void cancel(@NonNull Context context) {
    AlarmManager alarms = ContextCompat.getSystemService(context, AlarmManager.class);
    if (alarms != null) alarms.cancel(alarmIntent(context));
    NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
  }

  @NonNull
  private static PendingIntent alarmIntent(@NonNull Context context) {
    Intent intent = new Intent(context, WritingReminderReceiver.class).setAction(ACTION_REMIND);
    return PendingIntent.getBroadcast(context, REQUEST_ALARM, intent, immutable());
  }

  private static int immutable() {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
        ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        : PendingIntent.FLAG_UPDATE_CURRENT;
  }

  // --- Notification ------------------------------------------------------------------------------

  /**
   * @return true if a notification posted now would be shown: the app is allowed to notify
   *     (Android 13+ permission, or not switched off by the user) and the reminder channel is
   *     not blocked
   */
  public static boolean canNotify(@NonNull Context context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
      return false;
    }
    NotificationManagerCompat nm = NotificationManagerCompat.from(context);
    if (!nm.areNotificationsEnabled()) return false;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      NotificationChannel channel = nm.getNotificationChannel(CHANNEL_ID);
      return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
    return true;
  }

  /** Creates the "Writing reminder" channel (Android 8+); safe to call repeatedly. */
  static void ensureChannel(@NonNull Context context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
    NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
        context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_DEFAULT);
    channel.setDescription(context.getString(R.string.reminder_channel_description));
    channel.setLockscreenVisibility(NotificationCompat.VISIBILITY_PUBLIC);
    NotificationManager nm = ContextCompat.getSystemService(context, NotificationManager.class);
    if (nm != null) nm.createNotificationChannel(channel);
  }

  /** Posts the reminder, if notifications are allowed. Its text never comes from the diary. */
  static void show(@NonNull Context context) {
    if (!canNotify(context)) return;
    ensureChannel(context);
    // The lock screen itself, not a launcher alias: the alias may be switched off (App icon) while
    // the notification is showing. On top already, it gets the tap in onNewIntent. An action of its
    // own: if the intent looked like a tap on the app icon, Android would only bring a running app
    // to the front, without delivering the extra.
    Intent open = new Intent(context, LockScreenActivity.class)
        .setAction(ACTION_WRITE_TODAY)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(LockScreenActivity.EXTRA_WRITE_TODAY, true);
    PendingIntent content = PendingIntent.getActivity(context, REQUEST_OPEN, open, immutable());
    NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification_write)
        .setContentTitle(context.getString(R.string.reminder_notification_title))
        .setContentText(context.getString(R.string.reminder_notification_text))
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(content)
        .setAutoCancel(true);
    try {
      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
    } catch (SecurityException e) {
      // The permission was revoked between the check and the post: nothing to show.
    }
  }
}
