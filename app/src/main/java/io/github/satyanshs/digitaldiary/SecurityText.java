package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Color;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;

import com.google.android.material.color.MaterialColors;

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

  /**
   * Makes a filled button's label readable if the theme gives it a text colour too close to its
   * fill (the app theme currently sets colorOnPrimary to the same colour as colorPrimary, which
   * hides the label of every filled button). Falls back to black or white; does nothing when the
   * theme's colours already contrast, so it stops mattering once the theme is fixed.
   */
  static void ensureReadable(@NonNull Button button) {
    ColorStateList fill = ViewCompat.getBackgroundTintList(button);
    if (fill == null) return;
    int[] enabled = {android.R.attr.state_enabled};
    int bg = fill.getColorForState(enabled, fill.getDefaultColor());
    if (Color.alpha(bg) != 255) return; // only solid fills
    ColorStateList text = button.getTextColors();
    int fg = text.getColorForState(enabled, text.getDefaultColor());
    if (ColorUtils.calculateContrast(fg, bg) >= 3) return;
    int disabled = text.getColorForState(new int[] {-android.R.attr.state_enabled}, fg);
    int readable = MaterialColors.isColorLight(bg) ? Color.BLACK : Color.WHITE;
    button.setTextColor(new ColorStateList(
        new int[][] {{-android.R.attr.state_enabled}, {}}, new int[] {disabled, readable}));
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
}
