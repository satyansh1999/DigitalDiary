package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

/**
 * Base for the app's DialogFragments (backup dialogs, the Settings list dialog): marks the dialog
 * window {@code FLAG_SECURE} (see {@link SecureWindows}).
 */
public abstract class SecureDialogFragment extends DialogFragment {
  /**
   * DialogFragment creates its dialog ({@link #onCreateDialog}) while getting the layout
   * inflater, before {@code onStart()} shows it: marking the window secure here means no frame is
   * ever shown without the flag.
   */
  @NonNull
  @Override
  public LayoutInflater onGetLayoutInflater(@Nullable Bundle savedInstanceState) {
    LayoutInflater inflater = super.onGetLayoutInflater(savedInstanceState);
    SecureWindows.apply(getDialog());
    return inflater;
  }

  @Override
  public void onStart() {
    super.onStart();
    SecureWindows.apply(getDialog());
  }
}
