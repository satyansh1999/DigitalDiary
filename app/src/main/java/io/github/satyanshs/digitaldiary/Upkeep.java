package io.github.satyanshs.digitaldiary;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.TimeUnit;

/**
 * What has to be done regularly: emptying the trash of what has been there for 30 days, and making
 * automatic backups. It happens when the app is opened, once a day, and in the background while
 * the app is closed. Both ways may overlap, as each task checks by itself whether it has been done.
 *
 * <p>The background work exists only while the automatic backup is on. It needs no network.
 * Android decides when exactly it runs, and may delay it for hours. The database and the backups
 * have threads of their own, so nothing here keeps the app waiting.
 */
public final class Upkeep {
  private static final String WORK_NAME = "upkeep";
  /** Often enough for a backup on its day, although Android delays the work. */
  private static final int HOURS = 6;

  private Upkeep() {}

  /** Call once, when the app starts, after {@link DiaryRepository} and {@link AutoBackup}. */
  static void init(@NonNull Application app) {
    app.registerActivityLifecycleCallbacks(new OnOpened());
  }

  /** Starts the background work unless it exists. Can be called on any thread. */
  static void schedule(@NonNull Context context) {
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME,
        ExistingPeriodicWorkPolicy.KEEP,
        new PeriodicWorkRequest.Builder(UpkeepWorker.class, HOURS, TimeUnit.HOURS).build());
  }

  static void cancel(@NonNull Context context) {
    WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME);
  }

  /** What is done when the app is opened, also before the PIN is entered. */
  private static void run(@NonNull Context context) {
    DiaryRepository.getInstance().purgeTrash(DiaryRepository.ResultCallback.ignore());
    AutoBackup backup = AutoBackup.getInstance();
    if (backup.isEnabled()) {
      backup.runIfDue();
      schedule(context);
    }
  }

  /**
   * Android can keep the process of an app for weeks, so the start of the process is not enough:
   * this looks each time a screen appears whether a new day has begun.
   */
  private static final class OnOpened implements Application.ActivityLifecycleCallbacks {
    private int mLast;

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
      int today = Days.today();
      if (today == mLast) return;
      mLast = today;
      run(activity.getApplicationContext());
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {}

    @Override
    public void onActivityResumed(@NonNull Activity activity) {}

    @Override
    public void onActivityPaused(@NonNull Activity activity) {}

    @Override
    public void onActivityStopped(@NonNull Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {}
  }

  /** Public, because WorkManager creates it by its name. */
  public static final class UpkeepWorker extends Worker {
    public UpkeepWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
      super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {
      DiaryRepository.getInstance().purgeTrash(DiaryRepository.ResultCallback.ignore());
      try {
        AutoBackup.getInstance().runIfDueAndWait();
      } catch (InterruptedException e) {
        return Result.retry(); // Android stops the work
      }
      return Result.success(); // a failed backup is still due, so the next run tries again
    }
  }
}
