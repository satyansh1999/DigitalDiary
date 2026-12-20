package io.github.satyanshs.digitaldiary;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;

import java.util.Calendar;

/**
 * Fires at the daily reminder time ({@link WritingReminder#schedule}). Arms the next day's
 * alarm first, then shows the reminder unless it was switched off meanwhile or, with
 * "Skip days I wrote" on, there is already an entry dated today. Not exported: only this app's
 * own alarm can start it.
 */
public class WritingReminderReceiver extends BroadcastReceiver {

  @Override
  public void onReceive(@NonNull Context context, @NonNull Intent intent) {
    if (!WritingReminder.ACTION_REMIND.equals(intent.getAction())) return;
    final Context app = context.getApplicationContext();
    if (!WritingReminder.isEnabled(app)) {
      WritingReminder.cancel(app);
      return;
    }
    WritingReminder.reschedule(app);
    if (!WritingReminder.isSkipIfWritten(app)) {
      WritingReminder.show(app);
      return;
    }
    // Look for an entry dated today on the repository's thread; the broadcast stays alive
    // until the answer arrives (a COUNT query, well within the receiver's time limit).
    final PendingResult pending = goAsync();
    Calendar today = Calendar.getInstance();
    DiaryRepository.getInstance().countEntriesOnDay(today.get(Calendar.YEAR),
        today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH),
        new DiaryRepository.ResultCallback<Integer>() {
          @Override
          public void onSuccess(Integer count) {
            try {
              if (count == null || count == 0) WritingReminder.show(app);
            } finally {
              pending.finish();
            }
          }

          @Override
          public void onError(Exception e) {
            // Can't tell: remind anyway rather than stay silent.
            try {
              WritingReminder.show(app);
            } finally {
              pending.finish();
            }
          }
        });
  }
}
