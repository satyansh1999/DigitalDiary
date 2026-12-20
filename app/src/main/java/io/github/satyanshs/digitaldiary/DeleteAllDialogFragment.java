package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Final "Delete all data?" confirmation of {@link SettingsFragment} (after the PIN check), with
 * the number of months and entries and an "Export first" button. A DialogFragment, so it survives
 * rotation; the window is secure ({@link SecureDialogFragment}). The answer is sent once, as a
 * fragment result on the parent FragmentManager under {@link #REQUEST_KEY}: {@link #RESULT_CHOICE}
 * is {@link #CHOICE_DELETE}, {@link #CHOICE_EXPORT} or {@link #CHOICE_CANCEL}.
 */
public class DeleteAllDialogFragment extends SecureDialogFragment {
  static final String REQUEST_KEY = "deleteAllConfirm";
  static final String RESULT_CHOICE = "choice";
  static final int CHOICE_CANCEL = 0;
  static final int CHOICE_DELETE = 1;
  static final int CHOICE_EXPORT = 2;

  private static final String ARG_MONTHS = "months";
  private static final String ARG_ENTRIES = "entries";
  private static final String STATE_DELIVERED = "delivered";

  private boolean mDelivered;

  @NonNull
  static DeleteAllDialogFragment newInstance(int months, int entries) {
    DeleteAllDialogFragment dialog = new DeleteAllDialogFragment();
    Bundle args = new Bundle(2);
    args.putInt(ARG_MONTHS, months);
    args.putInt(ARG_ENTRIES, entries);
    dialog.setArguments(args);
    return dialog;
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    if (savedInstanceState != null) mDelivered = savedInstanceState.getBoolean(STATE_DELIVERED);
  }

  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    Bundle args = requireArguments();
    int monthCount = args.getInt(ARG_MONTHS);
    int entryCount = args.getInt(ARG_ENTRIES);
    String months = getResources().getQuantityString(R.plurals.month_count, monthCount, monthCount);
    String entries = getResources().getQuantityString(R.plurals.entry_count, entryCount, entryCount);
    return Dialogs.destructive(requireContext())
        .setTitle(R.string.delete_all_title)
        .setMessage(getString(R.string.delete_all_message, months, entries))
        .setNeutralButton(R.string.action_export_first, (d, which) -> deliver(CHOICE_EXPORT))
        .setNegativeButton(R.string.action_cancel, (d, which) -> deliver(CHOICE_CANCEL))
        .setPositiveButton(R.string.action_delete, (d, which) -> deliver(CHOICE_DELETE))
        .create();
  }

  @Override
  public void onCancel(@NonNull DialogInterface dialog) {
    super.onCancel(dialog);
    deliver(CHOICE_CANCEL);
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putBoolean(STATE_DELIVERED, mDelivered);
  }

  private void deliver(int choice) {
    if (mDelivered) return;
    mDelivered = true;
    Bundle result = new Bundle(1);
    result.putInt(RESULT_CHOICE, choice);
    getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
  }
}
