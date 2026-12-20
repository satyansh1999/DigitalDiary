package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.Nullable;

/**
 * Applies {@link WindowManager.LayoutParams#FLAG_SECURE} so diary content never appears in the
 * Recents thumbnail, screenshots, screen recordings or casting.
 *
 * <p>Activities call {@link #apply(Window)} before {@code setContentView}. Dialog and bottom-sheet
 * windows do NOT inherit the flag from their Activity, so every DialogFragment /
 * BottomSheetDialogFragment calls {@link #apply(Dialog)} (e.g. from {@code onStart()}).
 */
public final class SecureWindows {

  private SecureWindows() {}

  /** Marks an Activity window as secure. */
  public static void apply(@Nullable Window window) {
    if (window != null) {
      window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
    }
  }

  /** Marks a dialog's own window as secure. */
  public static void apply(@Nullable Dialog dialog) {
    if (dialog != null) {
      apply(dialog.getWindow());
    }
  }
}
