package io.github.satyanshs.digitaldiary;

import android.content.DialogInterface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Backup password bottom sheet.
 *
 * <ul>
 *   <li><b>EXPORT</b>: password and confirmation (show/hide toggles). At least
 *       {@link #MIN_LENGTH} characters is required; shorter than {@link #RECOMMENDED_LENGTH} or
 *       letters-only shows a non-blocking tip. A note says the password can't be recovered. On
 *       "Choose where to save" the password goes to {@link BackupController#onExportPasswordChosen}
 *       and the sheet closes.</li>
 *   <li><b>IMPORT</b>: one field. Submits to {@link BackupViewModel#submitImportPassword}, shows
 *       progress while decrypting, and stays open with "Wrong password." if the password check
 *       fails; closes when the import moves on (or fails for another reason).</li>
 *   <li><b>AUTOMATIC</b>: as EXPORT, for the automatic backup: turns it on with the folder chosen
 *       before, or changes its password ({@link AutoBackupViewModel}).</li>
 * </ul>
 * Password fields have {@code saveEnabled="false"}, the text is copied into a {@code char[]} and
 * cleared from the field when submitted, and nothing is put in a Bundle.
 */
public class BackupPasswordSheet extends SecureBottomSheet {

  /** Minimum backup password length. */
  static final int MIN_LENGTH = 8;
  /** Below this length a "longer is stronger" tip is shown. */
  static final int RECOMMENDED_LENGTH = 12;

  private static final String ARG_IMPORT = "import";
  private static final String ARG_AUTOMATIC = "automatic";
  private static final String ARG_FOLDER = "folder";

  private BackupViewModel mModel;
  private boolean mImport;
  private TextInputLayout mPasswordLayout;
  private EditText mPassword;
  private TextInputLayout mConfirmLayout;
  private EditText mConfirm;
  private LinearProgressIndicator mProgress;
  private Button mPrimary;

  @NonNull
  static BackupPasswordSheet newExport() {
    return create(false);
  }

  @NonNull
  static BackupPasswordSheet newImport() {
    return create(true);
  }

  /** @param folder to turn the automatic backup on with it, or null to change its password */
  @NonNull
  static BackupPasswordSheet newAutomatic(@Nullable Uri folder) {
    BackupPasswordSheet sheet = create(false);
    sheet.requireArguments().putBoolean(ARG_AUTOMATIC, true);
    sheet.requireArguments().putParcelable(ARG_FOLDER, folder);
    return sheet;
  }

  private static BackupPasswordSheet create(boolean isImport) {
    Bundle args = new Bundle();
    args.putBoolean(ARG_IMPORT, isImport);
    BackupPasswordSheet sheet = new BackupPasswordSheet();
    sheet.setArguments(args);
    return sheet;
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_backup_password, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mImport = requireArguments().getBoolean(ARG_IMPORT);
    mModel = new ViewModelProvider(requireActivity()).get(BackupViewModel.class);

    TextView title = view.findViewById(R.id.bp_title);
    TextView body = view.findViewById(R.id.bp_body);
    TextView note = view.findViewById(R.id.bp_note);
    mPasswordLayout = view.findViewById(R.id.bp_password_layout);
    mPassword = view.findViewById(R.id.bp_password);
    mConfirmLayout = view.findViewById(R.id.bp_confirm_layout);
    mConfirm = view.findViewById(R.id.bp_confirm);
    mProgress = view.findViewById(R.id.bp_progress);
    mPrimary = view.findViewById(R.id.bp_primary);

    if (mImport) {
      title.setText(R.string.backup_import_title);
      body.setText(R.string.backup_import_body);
      mConfirmLayout.setVisibility(View.GONE);
      note.setVisibility(View.GONE);
      mPrimary.setText(R.string.backup_import_action);
      mPassword.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
      mModel.getState().observe(getViewLifecycleOwner(), this::onImportState);
    } else {
      if (isAutomatic()) {
        title.setText(R.string.auto_backup_password_title);
        body.setText(R.string.auto_backup_password_body);
        mPrimary.setText(folder() == null ? R.string.auto_backup_password_save
            : R.string.auto_backup_password_turn_on);
      } else {
        title.setText(R.string.backup_export_title);
        body.setText(R.string.backup_export_body);
        mPrimary.setText(R.string.backup_export_choose_location);
      }
      mPassword.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
      mPassword.addTextChangedListener(new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
          mPasswordLayout.setError(null);
          updateStrengthTip(s);
        }
      });
      mConfirm.addTextChangedListener(new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
          mConfirmLayout.setError(null);
        }
      });
    }

    EditText last = mImport ? mPassword : mConfirm;
    last.setOnEditorActionListener((v, actionId, event) -> {
      if (actionId == EditorInfo.IME_ACTION_DONE) {
        onPrimary();
        return true;
      }
      return false;
    });
    mPrimary.setOnClickListener(v -> onPrimary());
    view.findViewById(R.id.bp_cancel).setOnClickListener(v -> {
      cancelFlow();
      dismiss();
    });
    mPassword.requestFocus();
  }

  private boolean isAutomatic() {
    return requireArguments().getBoolean(ARG_AUTOMATIC);
  }

  @Nullable
  private Uri folder() {
    return BundleCompat.getParcelable(requireArguments(), ARG_FOLDER, Uri.class);
  }

  /** Non-blocking strength tip under the export password. */
  private void updateStrengthTip(CharSequence s) {
    CharSequence tip = null;
    if (s.length() >= MIN_LENGTH) {
      if (s.length() < RECOMMENDED_LENGTH) {
        tip = getString(R.string.backup_password_weak_short);
      } else if (isLettersOnly(s)) {
        tip = getString(R.string.backup_password_weak_letters);
      }
    }
    mPasswordLayout.setHelperText(tip);
  }

  static boolean isLettersOnly(CharSequence s) {
    for (int i = 0; i < s.length(); i++) {
      if (!Character.isLetter(s.charAt(i))) return false;
    }
    return true;
  }

  private void onPrimary() {
    if (mImport) {
      submitImport();
    } else {
      submitExport();
    }
  }

  private void submitExport() {
    Editable pw = mPassword.getText();
    Editable confirm = mConfirm.getText();
    if (pw == null || pw.length() < MIN_LENGTH) {
      mPasswordLayout.setError(getString(R.string.backup_password_too_short));
      return;
    }
    if (confirm == null || !contentEquals(pw, confirm)) {
      mConfirmLayout.setError(getString(R.string.backup_password_mismatch));
      return;
    }
    char[] password = toChars(pw);
    pw.clear();
    confirm.clear();
    FragmentActivity activity = requireActivity();
    dismiss();
    if (isAutomatic()) {
      AutoBackupViewModel model = new ViewModelProvider(activity).get(AutoBackupViewModel.class);
      Uri folder = folder();
      if (folder == null) model.setPassword(password);
      else model.turnOn(folder, password);
      return;
    }
    ((BackupHost) activity).getBackupController().onExportPasswordChosen(password);
  }

  private void submitImport() {
    if (mModel.getState().getValue() == BackupViewModel.State.DECRYPTING) return;
    Editable pw = mPassword.getText();
    if (pw == null || pw.length() == 0) return;
    char[] password = toChars(pw);
    pw.clear();
    mPasswordLayout.setError(null);
    mModel.submitImportPassword(password);
  }

  private void onImportState(@Nullable BackupViewModel.State state) {
    if (state == null) return;
    switch (state) {
      case AWAITING_PASSWORD:
        setBusy(false);
        break;
      case DECRYPTING:
        setBusy(true);
        break;
      case WRONG_PASSWORD:
        setBusy(false);
        mPasswordLayout.setError(getString(R.string.backup_wrong_password));
        mPassword.requestFocus();
        break;
      default:
        // Moved on (importing, done, failed) or the ViewModel is new after process death.
        dismissAllowingStateLoss();
        break;
    }
  }

  private void setBusy(boolean busy) {
    mProgress.setVisibility(busy ? View.VISIBLE : View.INVISIBLE);
    mPrimary.setEnabled(!busy);
    mPasswordLayout.setEnabled(!busy);
  }

  @Override
  public void onCancel(@NonNull DialogInterface dialog) {
    super.onCancel(dialog);
    cancelFlow();
  }

  private void cancelFlow() {
    if (mModel == null) return;
    if (mImport) {
      mModel.cancelImport();
    }
    // Export: nothing is pending until a password was submitted.
  }

  private static char[] toChars(Editable text) {
    char[] out = new char[text.length()];
    text.getChars(0, text.length(), out, 0);
    return out;
  }

  private static boolean contentEquals(CharSequence a, CharSequence b) {
    if (a.length() != b.length()) return false;
    for (int i = 0; i < a.length(); i++) {
      if (a.charAt(i) != b.charAt(i)) return false;
    }
    return true;
  }
}
