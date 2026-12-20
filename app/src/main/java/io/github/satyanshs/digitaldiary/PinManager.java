package io.github.satyanshs.digitaldiary;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import java.nio.CharBuffer;
import java.util.Arrays;

/**
 * The user's PIN and security question: setting, checking, changing and resetting them, with
 * persistent lockouts after repeated wrong guesses.
 *
 * <p>Apart from {@link #get(Context)}, which wires in the Android storage and clock, everything
 * here is plain Java and is unit-tested on the JVM ({@code PinManagerTest}) with an in-memory
 * {@link KeyValueStore} and a fake {@link Clock}.
 *
 * <h2>Storage</h2>
 * Private SharedPreferences file {@value #PREFS_NAME} (see {@link SecurityEnv}), written with
 * {@code commit()}:
 * <table>
 *   <caption>Keys</caption>
 *   <tr><td>{@value #KEY_PIN}</td><td>PIN hash record ({@link CredentialHasher})</td></tr>
 *   <tr><td>{@value #KEY_QUESTION}</td><td>security question, plain text</td></tr>
 *   <tr><td>{@value #KEY_ANSWER}</td><td>hash record of the normalised answer
 *       ({@link CredentialHasher#normalizeAnswer})</td></tr>
 *   <tr><td>{@code pin.fails / pin.lastFail / pin.bootRef}</td><td>PIN lockout counter</td></tr>
 *   <tr><td>{@code answer.fails / answer.lastFail / answer.bootRef}</td><td>answer lockout counter</td></tr>
 * </table>
 * There is no "PIN not set" flag: a missing {@value #KEY_PIN} means first run (setup). A
 * present-but-unreadable record is <b>not</b> treated as "not set" (that would let anyone reach
 * setup and replace the PIN); verification simply fails and the user resets with the security
 * question.
 *
 * <h2>Lockout</h2>
 * See {@link LockoutPolicy} for the waits. Each attempt:
 * <ol>
 *   <li>is rejected without hashing while a wait is running ({@link Result.Status#LOCKED_OUT});</li>
 *   <li>otherwise increments and <b>commits</b> the failure counter before the slow hash runs,
 *       so killing the app mid-check still counts the attempt;</li>
 *   <li>resets the counter on success.</li>
 * </ol>
 * Waits are timed with {@link Clock#elapsedRealtime()}. After a reboot that clock restarts, so
 * a reboot is detected (elapsed time went backwards, or the estimated boot time
 * {@code currentTimeMillis - elapsedRealtime} moved by more than {@link #REBOOT_TOLERANCE_MS}) and
 * the wait is restarted from the beginning. Changing the device clock can therefore only make a
 * wait longer, never shorter.
 *
 * <h2>Threading</h2>
 * Methods that hash ({@code @WorkerThread}) take 0.1-0.4 s and must run off the main thread (use
 * {@link SecurityExecutor}). All state-changing methods are {@code synchronized}.
 */
public final class PinManager {

  static final String PREFS_NAME = "security_prefs";
  static final String KEY_PIN = "pin.record";
  static final String KEY_QUESTION = "answer.question";
  static final String KEY_ANSWER = "answer.record";

  /** How long a {@link ResetToken} from {@link #verifySecurityAnswer} stays valid. */
  static final long RESET_TOKEN_VALIDITY_MS = 5 * 60 * 1000L;
  /** Boot-time estimates that differ by more than this mean the device rebooted (or the clock changed). */
  static final long REBOOT_TOLERANCE_MS = 2 * 60 * 1000L;

  /** Minimum length of a normalised security answer. */
  public static final int MIN_ANSWER_LENGTH = 3;
  /** Maximum length of a custom security question. */
  public static final int MAX_QUESTION_LENGTH = 200;

  /** Keys and schedule of one lockout counter. */
  private static final class Counter {
    final String fails;
    final String lastFail;
    final String bootRef;
    final LockoutPolicy policy;

    Counter(String prefix, LockoutPolicy policy) {
      this.fails = prefix + ".fails";
      this.lastFail = prefix + ".lastFail";
      this.bootRef = prefix + ".bootRef";
      this.policy = policy;
    }
  }

  private static final Counter PIN_COUNTER = new Counter("pin", LockoutPolicy.PIN);
  private static final Counter ANSWER_COUNTER = new Counter("answer", LockoutPolicy.ANSWER);

  /** Outcome of a PIN or answer check. */
  public static final class Result {
    public enum Status {
      /** Correct. */
      OK,
      /** Wrong. {@link #waitMs} &gt; 0 if this failure started a lockout. */
      WRONG,
      /** Not checked because a lockout is running; {@link #waitMs} is the time left. */
      LOCKED_OUT
    }

    @NonNull public final Status status;
    /** Time until the next attempt is allowed (0 = no wait). */
    public final long waitMs;
    /** Only for a correct security answer: authorises one {@link #resetPin} call. */
    @Nullable public final ResetToken resetToken;

    Result(@NonNull Status status, long waitMs, @Nullable ResetToken resetToken) {
      this.status = status;
      this.waitMs = waitMs;
      this.resetToken = resetToken;
    }

    public boolean isOk() {
      return status == Status.OK;
    }
  }

  /**
   * Proof that the security answer was just entered correctly. Single use, valid for
   * {@link #RESET_TOKEN_VALIDITY_MS}, and only the most recent token is valid. Held in memory
   * only (a ViewModel), so process death means answering again.
   */
  public static final class ResetToken {
    final long expiresAtElapsed;

    private ResetToken(long expiresAtElapsed) {
      this.expiresAtElapsed = expiresAtElapsed;
    }
  }

  private static PinManager sInstance;

  private final KeyValueStore mStore;
  private final Clock mClock;
  private final CredentialHasher mHasher;
  /** The only token {@link #resetPin} will accept; null when none is outstanding. */
  private ResetToken mActiveToken;

  /** @return the process-wide instance backed by SharedPreferences {@value #PREFS_NAME}. */
  @NonNull
  public static synchronized PinManager get(@NonNull Context context) {
    if (sInstance == null) {
      Context app = context.getApplicationContext();
      sInstance = new PinManager(SecurityEnv.prefsStore(app, PREFS_NAME), SecurityEnv.SYSTEM_CLOCK,
          new CredentialHasher());
    }
    return sInstance;
  }

  @VisibleForTesting
  PinManager(@NonNull KeyValueStore store, @NonNull Clock clock, @NonNull CredentialHasher hasher) {
    mStore = store;
    mClock = clock;
    mHasher = hasher;
  }

  /** @return true once setup has stored a PIN (even if the stored record is unreadable). */
  public boolean isPinSet() {
    return mStore.getString(KEY_PIN) != null;
  }

  /** @return the stored security question, or null if none. */
  @Nullable
  public String getSecurityQuestion() {
    return mStore.getString(KEY_QUESTION);
  }

  /** @return milliseconds until a PIN attempt is allowed, or 0. */
  public synchronized long getPinLockoutMs() {
    return remainingWait(PIN_COUNTER);
  }

  /**
   * @return wrong PIN attempts since the last success or reset (persisted). Used by the lock
   *     screen to decide when to show the "forgot PIN" hint.
   */
  public synchronized long getPinFailures() {
    return mStore.getLong(PIN_COUNTER.fails, 0);
  }

  /** @return milliseconds until a security-answer attempt is allowed, or 0. */
  public synchronized long getAnswerLockoutMs() {
    return remainingWait(ANSWER_COUNTER);
  }

  /**
   * First-run setup: stores the PIN, question and answer in one commit.
   *
   * @throws IllegalStateException    if a PIN is already set, or the write failed
   * @throws IllegalArgumentException if the PIN, question or answer is not acceptable
   */
  @WorkerThread
  public synchronized void setInitialCredentials(@NonNull char[] pin, @NonNull String question,
                                                 @NonNull char[] answer) {
    if (isPinSet()) throw new IllegalStateException("PIN already set");
    requireValidPin(pin);
    String q = requireValidQuestion(question);
    char[] normalized = normalizedAnswer(answer);
    try {
      String pinRecord = mHasher.hash(pin);
      String answerRecord = mHasher.hash(normalized);
      requireCommit(mStore.edit()
          .putString(KEY_PIN, pinRecord)
          .putString(KEY_QUESTION, q)
          .putString(KEY_ANSWER, answerRecord));
    } finally {
      Arrays.fill(normalized, '\0');
    }
  }

  /** Checks the PIN (lock screen, "confirm with PIN"). See class docs for the lockout steps. */
  @WorkerThread
  @NonNull
  public synchronized Result verifyPin(@NonNull char[] pin) {
    return attempt(PIN_COUNTER, KEY_PIN, pin);
  }

  /**
   * Verifies {@code currentPin} (counting a failure like {@link #verifyPin}) and, if correct,
   * replaces it with {@code newPin}.
   *
   * @throws IllegalArgumentException if {@code newPin} breaks {@link PinRules}
   */
  @WorkerThread
  @NonNull
  public synchronized Result changePin(@NonNull char[] currentPin, @NonNull char[] newPin) {
    requireValidPin(newPin);
    Result result = attempt(PIN_COUNTER, KEY_PIN, currentPin);
    if (result.isOk()) {
      requireCommit(mStore.edit().putString(KEY_PIN, mHasher.hash(newPin)));
    }
    return result;
  }

  /**
   * Replaces the security question and answer. The caller must have verified the PIN first
   * ({@link PinFlows#showChangeSecurityQuestion} does). Resets the answer lockout.
   *
   * @throws IllegalArgumentException if the question or answer is not acceptable
   */
  @WorkerThread
  public synchronized void changeSecurityQuestion(@NonNull String question, @NonNull char[] answer) {
    String q = requireValidQuestion(question);
    char[] normalized = normalizedAnswer(answer);
    try {
      KeyValueStore.Editor editor = mStore.edit()
          .putString(KEY_QUESTION, q)
          .putString(KEY_ANSWER, mHasher.hash(normalized));
      clearCounter(editor, ANSWER_COUNTER);
      requireCommit(editor);
    } finally {
      Arrays.fill(normalized, '\0');
    }
  }

  /**
   * Checks the security answer ("forgot PIN"). On success the result carries a single-use
   * {@link ResetToken} for {@link #resetPin}.
   */
  @WorkerThread
  @NonNull
  public synchronized Result verifySecurityAnswer(@NonNull char[] answer) {
    char[] normalized = CredentialHasher.normalizeAnswer(CharBuffer.wrap(answer));
    try {
      Result result = attempt(ANSWER_COUNTER, KEY_ANSWER, normalized);
      if (!result.isOk()) return result;
      mActiveToken = new ResetToken(mClock.elapsedRealtime() + RESET_TOKEN_VALIDITY_MS);
      return new Result(Result.Status.OK, 0, mActiveToken);
    } finally {
      Arrays.fill(normalized, '\0');
    }
  }

  /**
   * Sets a new PIN after a correct security answer, and clears both lockout counters. The
   * token is used up whether or not this succeeds.
   *
   * @return false if the token is unknown, already used, superseded or expired
   * @throws IllegalArgumentException if {@code newPin} breaks {@link PinRules}
   */
  @WorkerThread
  public synchronized boolean resetPin(@NonNull ResetToken token, @NonNull char[] newPin) {
    requireValidPin(newPin);
    ResetToken active = mActiveToken;
    mActiveToken = null;
    if (active == null || active != token || mClock.elapsedRealtime() > token.expiresAtElapsed) {
      return false;
    }
    KeyValueStore.Editor editor = mStore.edit().putString(KEY_PIN, mHasher.hash(newPin));
    clearCounter(editor, PIN_COUNTER);
    clearCounter(editor, ANSWER_COUNTER);
    requireCommit(editor);
    return true;
  }

  // ---------------------------------------------------------------------------------------------

  /** The common check: lockout gate, count-then-hash, reset on success, rehash if needed. */
  private Result attempt(Counter counter, String recordKey, char[] secret) {
    long wait = remainingWait(counter);
    if (wait > 0) return new Result(Result.Status.LOCKED_OUT, wait, null);

    long now = mClock.elapsedRealtime();
    long failures = mStore.getLong(counter.fails, 0) + 1;
    // Count the attempt as failed BEFORE hashing; undone below if it was right.
    requireCommit(mStore.edit()
        .putLong(counter.fails, failures)
        .putLong(counter.lastFail, now)
        .putLong(counter.bootRef, bootReference(now)));

    String record = mStore.getString(recordKey);
    CredentialHasher.Verification v = mHasher.verify(secret, record);
    if (v == CredentialHasher.Verification.MATCH
        || v == CredentialHasher.Verification.MATCH_NEEDS_REHASH) {
      KeyValueStore.Editor editor = mStore.edit();
      clearCounter(editor, counter);
      if (v == CredentialHasher.Verification.MATCH_NEEDS_REHASH) {
        editor.putString(recordKey, mHasher.hash(secret));
      }
      editor.commit(); // best effort: a failed reset only means a stale counter
      return new Result(Result.Status.OK, 0, null);
    }
    return new Result(Result.Status.WRONG, counter.policy.delayAfterFailures(failures), null);
  }

  /** Time left in the counter's lockout, re-anchoring the wait after a reboot. */
  private long remainingWait(Counter counter) {
    long failures = mStore.getLong(counter.fails, 0);
    long delay = counter.policy.delayAfterFailures(failures);
    if (delay == 0) return 0;

    long now = mClock.elapsedRealtime();
    long bootRef = bootReference(now);
    long lastFail = mStore.getLong(counter.lastFail, now);
    long storedBootRef = mStore.getLong(counter.bootRef, bootRef);
    if (now < lastFail || Math.abs(bootRef - storedBootRef) > REBOOT_TOLERANCE_MS) {
      // Rebooted (or the wall clock jumped): we can't tell how long ago the failure was, so the
      // wait starts again from now.
      mStore.edit().putLong(counter.lastFail, now).putLong(counter.bootRef, bootRef).commit();
      return delay;
    }
    return Math.max(0, delay - (now - lastFail));
  }

  /** Estimated wall-clock time of the last boot. */
  private long bootReference(long elapsedNow) {
    return mClock.currentTimeMillis() - elapsedNow;
  }

  private static void clearCounter(KeyValueStore.Editor editor, Counter counter) {
    editor.remove(counter.fails).remove(counter.lastFail).remove(counter.bootRef);
  }

  private static void requireCommit(KeyValueStore.Editor editor) {
    if (!editor.commit()) throw new IllegalStateException("Could not save security settings");
  }

  private static void requireValidPin(char[] pin) {
    PinRules.Problem problem = PinRules.check(pin);
    if (problem != PinRules.Problem.OK) throw new IllegalArgumentException("Invalid PIN: " + problem);
  }

  private static String requireValidQuestion(String question) {
    String q = question.trim();
    if (q.isEmpty() || q.length() > MAX_QUESTION_LENGTH) {
      throw new IllegalArgumentException("Invalid question length");
    }
    return q;
  }

  /** @return the normalised answer (caller wipes it). */
  private static char[] normalizedAnswer(char[] answer) {
    char[] normalized = CredentialHasher.normalizeAnswer(CharBuffer.wrap(answer));
    if (normalized.length < MIN_ANSWER_LENGTH) {
      Arrays.fill(normalized, '\0');
      throw new IllegalArgumentException("Answer too short");
    }
    return normalized;
  }

  /** @return true if {@code answer} is long enough after normalisation (for inline UI checks). */
  public static boolean isAcceptableAnswer(@NonNull CharSequence answer) {
    char[] normalized = CredentialHasher.normalizeAnswer(answer);
    boolean ok = normalized.length >= MIN_ANSWER_LENGTH;
    Arrays.fill(normalized, '\0');
    return ok;
  }
}
