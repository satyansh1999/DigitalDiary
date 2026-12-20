package io.github.satyanshs.digitaldiary;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;

/**
 * Public entry points for PIN-related UI shown from inside the unlocked app (Settings etc.).
 * The UI team calls only these; the security team owns the sheets and logic behind them.
 *
 * <p>STUB: the security team implements the bodies.
 */
public final class PinFlows {

  /** Key in the result Bundle of {@link #requirePin}: {@code true} if the PIN was verified. */
  public static final String RESULT_OK = "ok";

  private PinFlows() {}

  /** Bottom sheet: current PIN, new PIN, confirm. Shows its own success/error message. */
  @MainThread
  public static void showChangePin(@NonNull FragmentActivity activity) {
  }

  /** Verifies the current PIN, then lets the user pick a new security question and answer. */
  @MainThread
  public static void showChangeSecurityQuestion(@NonNull FragmentActivity activity) {
  }

  /**
   * Asks for the current PIN (e.g. before "Delete all data"). The result is delivered through
   * {@code activity.getSupportFragmentManager().setFragmentResultListener(requestKey, owner,
   * (key, bundle) -> bundle.getBoolean(RESULT_OK))}; it is rotation-safe. Cancelling delivers
   * {@code false}.
   */
  @MainThread
  public static void requirePin(@NonNull FragmentActivity activity, @NonNull String requestKey,
                                @NonNull CharSequence reason) {
  }
}
