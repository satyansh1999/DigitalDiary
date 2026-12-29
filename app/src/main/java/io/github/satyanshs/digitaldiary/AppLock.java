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
 *   <li>{@link #lockNow()} locks at once ("Lock now"); {@link MainActivity} then shows the
 *       lock screen on top of itself.</li>
 *   <li>{@link LockScreenActivity} calls {@link #markUnlocked()} when the correct PIN is entered (and
 *       {@link PinSetupActivity} after first-run setup).</li>
 *   <li>{@link #init()} (called from {@link DiaryApplication#onCreate()}) registers an observer on
 *       {@link ProcessLifecycleOwner}. When the whole app goes to the background (its last
 *       visible Activity stops; ProcessLifecycleOwner waits ~700 ms, so rotations don't count),
 *       the app becomes locked again.</li>
 *   <li>{@link MainActivity#onStart()} checks {@link #isLocked()} and, if locked, starts
 *       {@link LockScreenActivity} in "relock" mode on top of itself, so the user returns to the
 *       same screen after entering the PIN.</li>
 * </ul>
 *
 * <p>{@link #launchExternal(Runnable)} (built on {@link #skipNextLock()}) lets code deliberately
 * send the user to another app's screen, for example the system file picker used by backup
 * export/import ({@link BackupController}), without being asked for the PIN on return. The request
 * is consumed the next time the app comes to the foreground. If the user stays away longer than
 * {@link #SKIP_LOCK_MAX_AWAY_MS} the skip is ignored and the app locks anyway, so opening the
 * picker and then leaving the phone does not leave the diary open.
 *
 * <p>{@link #cancelSkipNextLock()} withdraws a request. Call it first thing in every result
 * callback of such a screen: a picker can return in under ~700 ms, before ProcessLifecycleOwner
 * reported the app as stopped, and the unused skip would then exempt the user's next real trip
 * to the background from locking.
 *
 * <p>{@link #requestWrite} remembers that the user tapped the writing reminder: once unlocked,
 * {@link MainActivity} opens that day's entry. It holds only the date, is invisible while the
 * diary is locked, and is dropped when the app goes to the background or is locked, so an
 * abandoned unlock leaves nothing behind.
 *
 * <p>All methods are called on the main thread; the fields are {@code volatile} only as a
 * precaution. Nothing is persisted here (the PIN itself and the persistent wrong-guess lockout
 * live in {@link PinManager}).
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

  /** The day to write about after unlocking ({@link Days#number}); 0 = none. */
  private static volatile int sWriteRequest = 0;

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

  /**
   * @return true if the PIN must be entered before the diary may be shown. Also true once a
   *         {@link #skipNextLock()} trip has lasted longer than {@link #SKIP_LOCK_MAX_AWAY_MS}:
   *         this is checked here as well as in {@link #onAppForegrounded()}, because
   *         ProcessLifecycleOwner reports the app as started only after the first Activity's
   *         {@code onStart()} has returned, i.e. after {@link MainActivity#onStart()} asked.
   */
  public static boolean isLocked() {
    return isLocked(System.nanoTime());
  }

  @VisibleForTesting
  static boolean isLocked(long nowNanos) {
    lockIfAwayTooLong(nowNanos);
    return sLocked;
  }

  /** Called by {@link LockScreenActivity} after the correct PIN is entered. */
  public static void markUnlocked() {
    sLocked = false;
  }

  /**
   * Locks immediately ("Lock now" in the toolbar and Settings): the next
   * {@link MainActivity#onStart()} shows the lock screen. Also withdraws a pending
   * {@link #skipNextLock()}, so nothing can exempt the next return from the PIN, and a
   * {@link #requestWrite}.
   */
  public static void lockNow() {
    sLocked = true;
    sSkipNextLock = false;
    sSkippedBackgroundAtNanos = 0;
    sWriteRequest = 0;
  }

  /** Asks {@link MainActivity} to open the entry of {@code date} once the diary is unlocked. */
  static void requestWrite(int date) {
    sWriteRequest = date;
  }

  /** @return the date of a pending {@link #requestWrite}, or 0 if there is none or while locked. */
  static int writeRequest() {
    return isLocked() ? 0 : sWriteRequest;
  }

  /** The request was carried out (or can't be). */
  static void clearWriteRequest() {
    sWriteRequest = 0;
  }

  /** Don't re-lock the next time the app comes back to the foreground. */
  public static void skipNextLock() {
    sSkipNextLock = true;
  }

  /**
   * Withdraws a {@link #skipNextLock()} request, e.g. when the other app's screen failed to open,
   * or as soon as its result arrives. Without this the next ordinary trip to the background
   * would not lock the app.
   */
  public static void cancelSkipNextLock() {
    sSkipNextLock = false;
  }

  /**
   * Runs {@code launch} (which starts another app's screen, e.g.
   * {@code launcher.launch(...)} for a system file picker) with {@link #skipNextLock()} in effect,
   * so returning from that screen does not ask for the PIN.
   *
   * @return true if {@code launch} ran; false if it threw a RuntimeException (for example
   *         {@code ActivityNotFoundException} when no app can handle the request), in which case
   *         the skip has been withdrawn again
   */
  public static boolean launchExternal(@NonNull Runnable launch) {
    skipNextLock();
    try {
      launch.run();
      return true;
    } catch (RuntimeException e) {
      cancelSkipNextLock();
      return false;
    }
  }

  /** @return true while a {@link #skipNextLock()} request is pending. For unit tests. */
  @VisibleForTesting
  static boolean isSkipNextLockPending() {
    return sSkipNextLock;
  }

  /** The app's last visible Activity stopped: lock, unless {@link #skipNextLock()} was requested. */
  @VisibleForTesting
  static void onAppBackgrounded() {
    onAppBackgrounded(System.nanoTime());
  }

  @VisibleForTesting
  static void onAppBackgrounded(long nowNanos) {
    sWriteRequest = 0;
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
   * <p>ProcessLifecycleOwner dispatches this after the first Activity's {@code onStart()} has
   * returned, i.e. after {@link MainActivity#onStart()} checked {@link #isLocked()}, so
   * {@link #isLocked()} applies the same time limit itself.
   */
  @VisibleForTesting
  static void onAppForegrounded() {
    onAppForegrounded(System.nanoTime());
  }

  @VisibleForTesting
  static void onAppForegrounded(long nowNanos) {
    lockIfAwayTooLong(nowNanos);
    sSkippedBackgroundAtNanos = 0;
    sSkipNextLock = false;
  }

  /** Locks if the app went to the background under a skip more than the time limit ago. */
  private static void lockIfAwayTooLong(long nowNanos) {
    long awayStart = sSkippedBackgroundAtNanos;
    if (awayStart != 0 && (nowNanos - awayStart) / 1_000_000 > SKIP_LOCK_MAX_AWAY_MS) {
      sLocked = true;
    }
  }

  /** Restores the start-of-process state (locked, nothing pending). For unit tests only. */
  @VisibleForTesting
  static void reset() {
    sLocked = true;
    sWriteRequest = 0;
    sSkipNextLock = false;
    sSkippedBackgroundAtNanos = 0;
  }
}
