package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ProcessLifecycleOwner;

/**
 * Process-wide "is the diary locked?" state, used to show {@link LockScreenActivity} again when
 * the app comes back from the background.
 *
 * <p>How it works:
 * <ul>
 *   <li>A new process starts <b>locked</b>. This covers a normal launch and also Android
 *       recreating {@link MainActivity} directly from Recents after the process was killed.</li>
 *   <li>{@link LockScreenActivity} calls {@link #markUnlocked()} when the correct PIN is entered.</li>
 *   <li>{@link #init()} (called from {@link DiaryApplication#onCreate()}) registers an observer on
 *       {@link ProcessLifecycleOwner}. When the whole app goes to the background (its last
 *       visible Activity stops; ProcessLifecycleOwner waits ~700 ms, so rotations don't count),
 *       the app becomes locked again.</li>
 *   <li>{@link MainActivity#onStart()} checks {@link #isLocked()} and, if locked, starts
 *       {@link LockScreenActivity} in "relock" mode on top of itself, so the user returns to the
 *       same screen after entering the PIN.</li>
 * </ul>
 *
 * <p>{@link #skipNextLock()} lets code deliberately send the user to another app's screen (for
 * example the system "All files access" settings page, from {@link MonthFragment}) without
 * being asked for the PIN on return. The request is consumed the next time the app comes to the
 * foreground. If the user stays away longer than {@link #SKIP_LOCK_MAX_AWAY_MS} the skip is
 * ignored and the app locks anyway, so a trip to Settings followed by leaving the phone does not
 * leave the diary open. {@link #cancelSkipNextLock()} withdraws a request whose screen never opened.
 *
 * <p>All methods are called on the main thread; the fields are {@code volatile} only as a
 * precaution. Nothing is persisted.
 */
public final class AppLock {

  /** True until the PIN is entered, and again after the app goes to the background. */
  private static volatile boolean sLocked = true;
  /** Set by {@link #skipNextLock()}; cleared the next time the app returns to the foreground. */
  private static volatile boolean sSkipNextLock = false;
  /**
   * {@link System#nanoTime()} when the app went to the background while a skip was pending, or
   * 0 if it did not. Used to enforce {@link #SKIP_LOCK_MAX_AWAY_MS}.
   */
  private static volatile long sSkippedBackgroundAtNanos = 0;

  /** Longest time away (e.g. in system Settings) that {@link #skipNextLock()} still covers. */
  static final long SKIP_LOCK_MAX_AWAY_MS = 2 * 60 * 1000;

  private AppLock() {}

  /**
   * Starts watching the app's foreground/background state. Call once per process, from
   * {@link DiaryApplication#onCreate()}.
   */
  public static void init() {
    ProcessLifecycleOwner.get().getLifecycle().addObserver(new DefaultLifecycleObserver() {
      @Override
      public void onStart(@NonNull LifecycleOwner owner) {
        onAppForegrounded();
      }

      @Override
      public void onStop(@NonNull LifecycleOwner owner) {
        onAppBackgrounded();
      }
    });
  }

  /** @return true if the PIN must be entered before the diary may be shown. */
  public static boolean isLocked() {
    return sLocked;
  }

  /** Called by {@link LockScreenActivity} after the correct PIN is entered. */
  public static void markUnlocked() {
    sLocked = false;
  }

  /** Don't re-lock the next time the app comes back to the foreground. */
  public static void skipNextLock() {
    sSkipNextLock = true;
  }

  /**
   * Withdraws a {@link #skipNextLock()} request, e.g. when the other app's screen failed to open.
   * Without this the next ordinary trip to the background would not lock the app.
   */
  public static void cancelSkipNextLock() {
    sSkipNextLock = false;
  }

  /** The app's last visible Activity stopped: lock, unless {@link #skipNextLock()} was requested. */
  @VisibleForTesting
  static void onAppBackgrounded() {
    onAppBackgrounded(System.nanoTime());
  }

  @VisibleForTesting
  static void onAppBackgrounded(long nowNanos) {
    if (sSkipNextLock) {
      sSkippedBackgroundAtNanos = nowNanos;
    } else {
      sLocked = true;
    }
  }

  /**
   * The app became visible again: a pending {@link #skipNextLock()} has now been used up. If the
   * user was away longer than {@link #SKIP_LOCK_MAX_AWAY_MS}, lock anyway.
   *
   * <p>ProcessLifecycleOwner dispatches this from the first Activity's {@code super.onStart()},
   * i.e. before {@link MainActivity#onStart()} checks {@link #isLocked()}.
   */
  @VisibleForTesting
  static void onAppForegrounded() {
    onAppForegrounded(System.nanoTime());
  }

  @VisibleForTesting
  static void onAppForegrounded(long nowNanos) {
    long awayStart = sSkippedBackgroundAtNanos;
    if (awayStart != 0 && (nowNanos - awayStart) / 1_000_000 > SKIP_LOCK_MAX_AWAY_MS) {
      sLocked = true;
    }
    sSkippedBackgroundAtNanos = 0;
    sSkipNextLock = false;
  }

  /** Restores the start-of-process state (locked, no pending skip). For unit tests only. */
  @VisibleForTesting
  static void reset() {
    sLocked = true;
    sSkipNextLock = false;
    sSkippedBackgroundAtNanos = 0;
  }
}
