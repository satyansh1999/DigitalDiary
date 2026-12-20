package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * "Unencrypted older backup — import it?" confirmation, shown by {@link BackupController} when
 * the chosen file is a plain v2.0 CSV or v1 {@code ==>>} backup (e.g. exported by the old app).
 * Import calls {@link BackupViewModel#confirmPlainImport()}; Cancel/Back
 * {@link BackupViewModel#cancelImport()}. Dismisses itself if the ViewModel no longer waits
 * for it (e.g. restored after process death).
 */
public class BackupConfirmDialog extends SecureDialogFragment {

  private static final String ARG_COUNT = "count";

  private BackupViewModel mModel;
  private boolean mAnswered;

  @NonNull
  static BackupConfirmDialog newInstance(int entryCount) {
    Bundle args = new Bundle();
    args.putInt(ARG_COUNT, entryCount);
    BackupConfirmDialog dialog = new BackupConfirmDialog();
    dialog.setArguments(args);
    return dialog;
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mModel = new ViewModelProvider(requireActivity()).get(BackupViewModel.class);
    mModel.getState().observe(this, state -> {
      if (state != BackupViewModel.State.AWAITING_CONFIRM) dismissAllowingStateLoss();
    });
  }

  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    int count = requireArguments().getInt(ARG_COUNT);
    return new MaterialAlertDialogBuilder(requireContext())
        .setTitle(R.string.backup_plain_title)
        .setMessage(getResources().getQuantityString(R.plurals.backup_plain_message, count, count))
        .setPositiveButton(R.string.backup_import_action, (d, which) -> answer(true))
        .setNegativeButton(R.string.security_action_cancel, (d, which) -> answer(false))
        .create();
  }

  @Override
  public void onCancel(@NonNull DialogInterface dialog) {
    super.onCancel(dialog);
    answer(false);
  }

  private void answer(boolean importIt) {
    if (mAnswered) return;
    mAnswered = true;
    if (importIt) {
      mModel.confirmPlainImport();
    } else {
      mModel.cancelImport();
    }
  }
}
