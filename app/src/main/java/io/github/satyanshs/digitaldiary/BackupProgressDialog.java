package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Small non-cancellable progress dialog shown by {@link BackupController} while a backup is
 * being read, encrypted/written or imported. It follows {@link BackupViewModel#getState()} and
 * dismisses itself when that work ends (also when restored after process death, where the new
 * ViewModel is idle).
 */
public class BackupProgressDialog extends SecureDialogFragment {

  private TextView mText;

  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    setCancelable(false);
    View view = getLayoutInflater().inflate(R.layout.dialog_backup_progress, null);
    mText = view.findViewById(R.id.backup_progress_text);
    return new MaterialAlertDialogBuilder(requireContext()).setView(view).create();
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    BackupViewModel model = new ViewModelProvider(requireActivity()).get(BackupViewModel.class);
    model.getState().observe(this, this::onState);
  }

  private void onState(@Nullable BackupViewModel.State state) {
    if (state == null) return;
    int text;
    switch (state) {
      case EXPORTING:
        text = R.string.backup_progress_export;
        break;
      case READING:
        text = R.string.backup_progress_read;
        break;
      case IMPORTING:
        text = R.string.backup_progress_import;
        break;
      default:
        dismissAllowingStateLoss();
        return;
    }
    if (mText != null) mText.setText(text);
  }

  @Override
  public void onStart() {
    super.onStart();
    // The dialog view exists now; show the current state's text.
    BackupViewModel model = new ViewModelProvider(requireActivity()).get(BackupViewModel.class);
    onState(model.getState().getValue());
  }
}
