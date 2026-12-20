package io.github.satyanshs.digitaldiary;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Builds and shows the app's Material alert dialogs. Every dialog window is marked secure with
 * {@link SecureWindows} (dialog windows do not inherit FLAG_SECURE from their Activity).
 *
 * <p>These dialogs are plain AlertDialogs, not DialogFragments: they are closed (not restored)
 * when the screen rotates, which is acceptable for short confirmations.
 */
public final class Dialogs {

  private Dialogs() {}

  /** @return a builder for an ordinary dialog. */
  @NonNull
  public static MaterialAlertDialogBuilder builder(@NonNull Context context) {
    return new MaterialAlertDialogBuilder(context);
  }

  /**
   * @return a builder for confirming an irreversible action: the positive button is red
   *         (ThemeOverlay.DigitalDiary.MaterialAlertDialog.Destructive).
   */
  @NonNull
  public static MaterialAlertDialogBuilder destructive(@NonNull Context context) {
    return new MaterialAlertDialogBuilder(context,
        R.style.ThemeOverlay_DigitalDiary_MaterialAlertDialog_Destructive);
  }

  /** Creates the dialog, marks its window secure and shows it. */
  @NonNull
  public static AlertDialog show(@NonNull MaterialAlertDialogBuilder builder) {
    AlertDialog dialog = builder.create();
    SecureWindows.apply(dialog);
    dialog.show();
    return dialog;
  }
}
