package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.res.Resources;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/** User-facing text shared by the security screens. */
final class SecurityText {

  private SecurityText() {}

  /** @return e.g. "30 seconds", "5 min", "4 hours" (rounded up). */
  @NonNull
  static String duration(@NonNull Resources res, long ms) {
    long seconds = Math.max(1, (ms + 999) / 1000);
    if (seconds < 60) {
      return res.getQuantityString(R.plurals.security_duration_seconds, (int) seconds, (int) seconds);
    }
    long minutes = (seconds + 59) / 60;
    if (minutes <= 120) {
      return res.getQuantityString(R.plurals.security_duration_minutes, (int) minutes, (int) minutes);
    }
    long hours = (minutes + 59) / 60;
    return res.getQuantityString(R.plurals.security_duration_hours, (int) hours, (int) hours);
  }

  /** @return the message for a rejected new PIN. */
  @StringRes
  static int pinProblem(@NonNull PinRules.Problem problem) {
    switch (problem) {
      case TOO_SHORT:
        return R.string.security_pin_too_short;
      case TOO_LONG:
        return R.string.security_pin_too_long;
      case INVALID_DIGIT:
        return R.string.security_pin_invalid_digit;
      case ALL_SAME:
        return R.string.security_pin_all_same;
      case SEQUENCE:
      default:
        return R.string.security_pin_sequence;
    }
  }

  /** The last toast shown, cancelled before the next one so repeated messages do not queue. */
  @Nullable private static Toast sLastToast;

  /**
   * Short toast on the application context, so it survives the Activity finishing. Replaces any
   * toast still showing from an earlier call (for example several "Incorrect PIN" in a row would
   * otherwise delay the lockout message). Main thread only.
   */
  static void toast(@NonNull Context context, @NonNull CharSequence text) {
    if (sLastToast != null) sLastToast.cancel();
    sLastToast = Toast.makeText(context.getApplicationContext(), text, Toast.LENGTH_SHORT);
    sLastToast.show();
  }

  static void toast(@NonNull Context context, @StringRes int text) {
    toast(context, context.getString(text));
  }

  /** Like {@link #toast(Context, CharSequence)} but long, for messages with a hint to read. */
  static void longToast(@NonNull Context context, @NonNull CharSequence text) {
    if (sLastToast != null) sLastToast.cancel();
    sLastToast = Toast.makeText(context.getApplicationContext(), text, Toast.LENGTH_LONG);
    sLastToast.show();
  }
}
