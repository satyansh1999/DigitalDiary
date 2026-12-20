package io.github.satyanshs.digitaldiary;

import androidx.fragment.app.DialogFragment;

/** Base for the backup dialogs: marks the dialog window {@code FLAG_SECURE} (see {@link SecureWindows}). */
public abstract class SecureDialogFragment extends DialogFragment {
  @Override
  public void onStart() {
    super.onStart();
    SecureWindows.apply(getDialog());
  }
}
