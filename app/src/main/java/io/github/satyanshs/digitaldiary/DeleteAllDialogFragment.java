package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.PluralsRes;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Final "Delete all data?" confirmation of {@link SettingsFragment} (after the PIN check), with
 * the number of months, entries, deleted entries in the trash and drafts, and an "Export first"
 * button if there is something to export. A DialogFragment, so it survives rotation; the window is secure ({@link SecureDialogFragment}). The answer is sent once, as a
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
  private static final String ARG_TRASH = "trash";
  private static final String ARG_DRAFTS = "drafts";
  private static final String ARG_BACKUPS_STAY = "backupsStay";
  private static final String STATE_DELIVERED = "delivered";

  private boolean mDelivered;

  /** What would be deleted. */
  static final class Counts {
    int months;
    int entries;
    int trash;
    int drafts;

    boolean isEmpty() {
      return months == 0 && entries == 0 && trash == 0 && drafts == 0;
    }
  }

  /** @param backupsStay whether there are files of the automatic backup, which are not deleted */
  @NonNull
  static DeleteAllDialogFragment newInstance(@NonNull Counts counts, boolean backupsStay) {
    DeleteAllDialogFragment dialog = new DeleteAllDialogFragment();
    Bundle args = new Bundle(5);
    args.putInt(ARG_MONTHS, counts.months);
    args.putInt(ARG_ENTRIES, counts.entries);
    args.putInt(ARG_TRASH, counts.trash);
    args.putInt(ARG_DRAFTS, counts.drafts);
    args.putBoolean(ARG_BACKUPS_STAY, backupsStay);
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
    // An export holds the months and entries, but neither the trash nor drafts.
    boolean canExport = args.getInt(ARG_MONTHS) > 0 || args.getInt(ARG_ENTRIES) > 0;
    MaterialAlertDialogBuilder dialog = Dialogs.destructive(requireContext())
        .setTitle(R.string.delete_all_title)
        .setMessage(message(args, canExport))
        .setNegativeButton(R.string.action_cancel, (d, which) -> deliver(CHOICE_CANCEL))
        .setPositiveButton(R.string.action_delete, (d, which) -> deliver(CHOICE_DELETE));
    if (canExport) {
      dialog.setNeutralButton(R.string.action_export_first, (d, which) -> deliver(CHOICE_EXPORT));
    }
    return dialog.create();
  }

  @NonNull
  private String message(@NonNull Bundle args, boolean canExport) {
    StringBuilder out = new StringBuilder(getString(R.string.delete_all_list));
    addLine(out, R.plurals.month_count, args.getInt(ARG_MONTHS));
    addLine(out, R.plurals.entry_count, args.getInt(ARG_ENTRIES));
    addLine(out, R.plurals.delete_all_trash, args.getInt(ARG_TRASH));
    addLine(out, R.plurals.delete_all_drafts, args.getInt(ARG_DRAFTS));
    out.append("\n\n").append(getString(R.string.delete_all_no_undo));
    if (args.getBoolean(ARG_BACKUPS_STAY)) {
      out.append("\n\n").append(getString(R.string.delete_all_backups_stay));
    }
    if (canExport) {
      out.append("\n\n").append(getString(args.getInt(ARG_TRASH) > 0
          ? R.string.delete_all_export_hint_trash : R.string.delete_all_export_hint));
    }
    return out.toString();
  }

  private void addLine(@NonNull StringBuilder out, @PluralsRes int what, int count) {
    if (count == 0) return;
    out.append('\n').append(getString(R.string.delete_all_list_item,
        getResources().getQuantityString(what, count, count)));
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
