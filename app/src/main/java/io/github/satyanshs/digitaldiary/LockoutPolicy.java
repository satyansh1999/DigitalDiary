package io.github.satyanshs.digitaldiary;

/**
 * How long the user must wait after repeated wrong guesses (pure Java). The counters themselves
 * are persisted by {@link PinManager}; this class only maps "failures so far" to a wait.
 *
 * <table>
 *   <caption>PIN ({@link #PIN})</caption>
 *   <tr><th>Failed attempts</th><th>Wait before the next attempt</th></tr>
 *   <tr><td>1-4</td><td>none</td></tr>
 *   <tr><td>5</td><td>30 s</td></tr>
 *   <tr><td>6</td><td>1 min</td></tr>
 *   <tr><td>7</td><td>5 min</td></tr>
 *   <tr><td>8</td><td>15 min</td></tr>
 *   <tr><td>9</td><td>30 min</td></tr>
 *   <tr><td>10+</td><td>60 min</td></tr>
 * </table>
 *
 * <table>
 *   <caption>Security answer ({@link #ANSWER})</caption>
 *   <tr><th>Failed attempts</th><th>Wait before the next attempt</th></tr>
 *   <tr><td>1-3</td><td>none</td></tr>
 *   <tr><td>4</td><td>15 min</td></tr>
 *   <tr><td>5</td><td>1 h</td></tr>
 *   <tr><td>6</td><td>4 h</td></tr>
 *   <tr><td>7+</td><td>24 h</td></tr>
 * </table>
 *
 * <p>The answer schedule is much stricter because an answer is easier to guess or research than
 * a PIN, and a correct answer resets the PIN.
 */
public final class LockoutPolicy {

  private static final long SECOND = 1000L;
  private static final long MINUTE = 60 * SECOND;
  private static final long HOUR = 60 * MINUTE;

  /** Lockout schedule for PIN attempts (lock screen, change PIN, "confirm with PIN"). */
  public static final LockoutPolicy PIN = new LockoutPolicy(4,
      30 * SECOND, MINUTE, 5 * MINUTE, 15 * MINUTE, 30 * MINUTE, 60 * MINUTE);

  /** Lockout schedule for security-answer attempts ("forgot PIN"). */
  public static final LockoutPolicy ANSWER = new LockoutPolicy(3,
      15 * MINUTE, HOUR, 4 * HOUR, 24 * HOUR);

  private final int mFreeAttempts;
  private final long[] mDelaysMs;

  private LockoutPolicy(int freeAttempts, long... delaysMs) {
    mFreeAttempts = freeAttempts;
    mDelaysMs = delaysMs;
  }

  /** @return attempts that can fail without any wait. */
  public int getFreeAttempts() {
    return mFreeAttempts;
  }

  /**
   * @param failures consecutive failed attempts so far (including the one just made)
   * @return how long to wait, counted from the last failure, before another attempt is allowed
   */
  public long delayAfterFailures(long failures) {
    if (failures <= mFreeAttempts) return 0;
    long index = Math.min(failures - mFreeAttempts - 1, mDelaysMs.length - 1);
    return mDelaysMs[(int) index];
  }
}
