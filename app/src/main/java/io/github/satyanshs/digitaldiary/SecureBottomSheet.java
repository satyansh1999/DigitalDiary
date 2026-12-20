package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.os.Bundle;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Base class for the security bottom sheets:
 * <ul>
 *   <li>marks the sheet's own window {@code FLAG_SECURE} ({@link SecureWindows}; dialog windows
 *       don't inherit it from the Activity);</li>
 *   <li>opens fully expanded and is not draggable, so a swipe on the keypad can't move or close
 *       the sheet half-way (Cancel, Back or a tap outside close it);</li>
 *   <li>resizes for the keyboard;</li>
 *   <li>optionally uses Material 3's dark bottom-sheet theme ({@link #useDarkTheme()}), for
 *       sheets shown over the black lock screen.</li>
 * </ul>
 */
public abstract class SecureBottomSheet extends BottomSheetDialogFragment {

  /** @return true to show the sheet with dark colours regardless of the app theme. */
  protected boolean useDarkTheme() {
    return false;
  }

  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    // Dark sheets use Material's complete dark bottom-sheet theme rather than an overlay on the
    // app theme: the app's colorPrimary/colorOnPrimary are tuned for its light screens and made
    // the filled buttons and the keypad's check key unreadable on the dark sheet.
    int theme = useDarkTheme()
        ? com.google.android.material.R.style.Theme_Material3_Dark_BottomSheetDialog
        : getTheme();
    BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), theme);
    BottomSheetBehavior<?> behavior = dialog.getBehavior();
    behavior.setSkipCollapsed(true);
    behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    behavior.setDraggable(false);
    SecureWindows.apply(dialog); // again in onStart(); setting it before show() avoids any unsecured frame
    return dialog;
  }

  @Override
  public void onStart() {
    super.onStart();
    Dialog dialog = getDialog();
    SecureWindows.apply(dialog);
    if (dialog != null && dialog.getWindow() != null) {
      dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
  }
}
