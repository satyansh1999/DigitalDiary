package io.github.satyanshs.digitaldiary;

import android.os.Bundle;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

/**
 * Public entry points for PIN-related UI shown from inside the unlocked app (Settings etc.).
 * The UI team calls only these; the security code owns the sheets and logic behind them
 * ({@link PinSheet}, {@link SecurityQuestionSheet}, {@link PinManager}).
 *
 * <p>All sheets are shown on {@code activity.getSupportFragmentManager()}. Calling a method again
 * while its sheet is already open does nothing.
 */
public final class PinFlows {

  /** Key in the result Bundle of {@link #requirePin}: {@code true} if the PIN was verified. */
  public static final String RESULT_OK = "ok";

  private static final String TAG_CHANGE_PIN = "pin.change";
  private static final String TAG_CHANGE_QUESTION = "pin.changeQuestion";
  private static final String TAG_REQUIRE_PREFIX = "pin.require.";

  private PinFlows() {}

  /** Bottom sheet: current PIN, new PIN, confirm. Shows its own success/error message. */
  @MainThread
  public static void showChangePin(@NonNull FragmentActivity activity) {
    show(activity, PinSheet.newChange(), TAG_CHANGE_PIN);
  }

  /** Verifies the current PIN, then lets the user pick a new security question and answer. */
  @MainThread
  public static void showChangeSecurityQuestion(@NonNull FragmentActivity activity) {
    show(activity, PinSheet.newVerifyThenEditQuestion(
        activity.getString(R.string.security_change_question_title)), TAG_CHANGE_QUESTION);
  }

  /**
   * Asks for the current PIN (e.g. before "Delete all data"). The result is delivered through
   * {@code activity.getSupportFragmentManager().setFragmentResultListener(requestKey, owner,
   * (key, bundle) -> bundle.getBoolean(RESULT_OK))}; it is rotation-safe. Cancelling delivers
   * {@code false}.
   *
   * <p>Wrong PINs count towards the same persistent lockout as the lock screen; during a lockout
   * the sheet shows how long to wait. If the sheet cannot be shown (the Activity's state is
   * already saved) {@code false} is delivered.
   */
  @MainThread
  public static void requirePin(@NonNull FragmentActivity activity, @NonNull String requestKey,
                                @NonNull CharSequence reason) {
    if (!show(activity, PinSheet.newVerify(requestKey, reason), TAG_REQUIRE_PREFIX + requestKey)) {
      Bundle result = new Bundle();
      result.putBoolean(RESULT_OK, false);
      activity.getSupportFragmentManager().setFragmentResult(requestKey, result);
    }
  }

  /** @return false if the sheet could not be shown. */
  private static boolean show(FragmentActivity activity, PinSheet sheet, String tag) {
    FragmentManager fm = activity.getSupportFragmentManager();
    if (fm.isStateSaved()) return false;
    if (fm.findFragmentByTag(tag) == null) sheet.show(fm, tag);
    return true;
  }
}
