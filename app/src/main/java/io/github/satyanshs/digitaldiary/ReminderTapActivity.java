package io.github.satyanshs.digitaldiary;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a tap on the writing reminder starts. It shows nothing: it opens the lock screen with
 * {@link LockScreenActivity#EXTRA_WRITE_TODAY} and closes.
 *
 * <p>The notification can't do that by itself. If the app is in Recents, the lock screen has to
 * come on top of what is open there, and otherwise it has to start the app as the app icon does.
 * With one intent for both, Android sometimes only brings the app to the front, without telling it
 * about the tap, or the app icon puts a second lock screen on top of the first.
 *
 * <p>It has a task of its own (no affinity, not in Recents), so it never becomes part of the
 * diary's.
 */
public final class ReminderTapActivity extends Activity {

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    // The lock screen itself, not a launcher alias: which one is switched on (App icon) may have
    // changed. On top already, it gets the tap in onNewIntent.
    Intent open = new Intent(this, LockScreenActivity.class)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(LockScreenActivity.EXTRA_WRITE_TODAY, true);
    if (!openInRunningTask(open)) {
      startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    finish(); // Theme.NoDisplay requires it here
    overridePendingTransition(0, 0);
  }

  /** @return false if the diary has no task with open screens (also those of a killed process) */
  private boolean openInRunningTask(@NonNull Intent open) {
    ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
    for (ActivityManager.AppTask task : manager.getAppTasks()) {
      try {
        ActivityManager.RecentTaskInfo info = task.getTaskInfo();
        ComponentName root = info.baseIntent.getComponent();
        if (root != null && root.getClassName().equals(ReminderTapActivity.class.getName())) {
          continue;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && info.numActivities == 0) continue;
        task.startActivity(this, open, null);
        return true;
      } catch (RuntimeException e) {
        // The task has just been closed.
      }
    }
    return false;
  }
}
