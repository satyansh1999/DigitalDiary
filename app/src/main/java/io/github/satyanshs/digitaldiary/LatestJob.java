package io.github.satyanshs.digitaldiary;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.util.concurrent.Executor;

/**
 * Runs work in the background where only the newest one counts: work that has been overtaken is
 * skipped if it hasn't started, and its result is dropped otherwise. So quick typing never shows
 * the result of an older search after that of a newer one.
 */
final class LatestJob<T> {

  interface Work<T> {
    @WorkerThread
    @NonNull
    T run();
  }

  interface Done<T> {
    @MainThread
    void onDone(@NonNull T result);
  }

  private final Executor mWorker;
  private final Executor mMain;
  /** Written on the main thread only. */
  private volatile int mNewest;

  LatestJob(@NonNull Executor worker, @NonNull Executor main) {
    mWorker = worker;
    mMain = main;
  }

  @MainThread
  void run(@NonNull Work<T> work, @NonNull Done<T> done) {
    int number = mNewest + 1;
    mNewest = number;
    mWorker.execute(() -> {
      if (number != mNewest) return;
      T result = work.run();
      mMain.execute(() -> {
        if (number == mNewest) done.onDone(result);
      });
    });
  }
}
