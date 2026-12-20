package io.github.satyanshs.digitaldiary;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;

/**
 * Re-arms the daily writing reminder after events that drop or shift alarms: a reboot, an app
 * update, a change of the clock or time zone, and exact alarms being allowed again (Android 12+;
 * revoking them cancels the app's alarms). It only reschedules (never shows anything),
 * so it is harmless if another app sends it a broadcast.
 */
public class WritingReminderRescheduler extends BroadcastReceiver {

  @Override
  public void onReceive(@NonNull Context context, @NonNull Intent intent) {
    String action = intent.getAction();
    if (Intent.ACTION_BOOT_COMPLETED.equals(action)
        || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
        || Intent.ACTION_TIME_CHANGED.equals(action)
        || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
        || AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)) {
      WritingReminder.reschedule(context.getApplicationContext());
    }
  }
}
