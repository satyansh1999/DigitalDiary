package io.github.satyanshs.digitaldiary;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One background thread for slow security work (PBKDF2 hashing of the PIN, answer and backup
 * password, encrypting/decrypting backups), with results posted back to the main thread.
 *
 * <p>A single thread means checks run one at a time in submission order, which also keeps the
 * lockout counters consistent. Screens additionally ignore input while a task they started is in
 * flight ({@link SecureTaskViewModel#isBusy()}).
 */
final class SecurityExecutor {

  /** Work to run in the background. */
  interface Task<T> {
    @WorkerThread
    T run() throws Exception;
  }

  /** Receives the outcome on the main thread. */
  interface Callback<T> {
    @MainThread
    void onSuccess(T result);

    @MainThread
    void onError(@NonNull Exception e);
  }

  private static final ExecutorService EXECUTOR =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "DigitalDiary-security"));
  private static final Handler MAIN = new Handler(Looper.getMainLooper());

  private SecurityExecutor() {}

  /** Runs {@code task} in the background and delivers its result to {@code callback} on the main thread. */
  static <T> void execute(@NonNull Task<T> task, @NonNull Callback<T> callback) {
    EXECUTOR.execute(() -> {
      try {
        T result = task.run();
        MAIN.post(() -> callback.onSuccess(result));
      } catch (Exception e) {
        MAIN.post(() -> callback.onError(e));
      }
    });
  }
}
