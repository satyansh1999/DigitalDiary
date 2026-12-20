package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.net.Uri;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Owns the encrypted export/import flows: the system file pickers (Storage Access Framework, so no
 * storage permission is needed), the password sheet, the "unencrypted older backup" dialog, the
 * progress dialog and the result messages. Created once in {@link MainActivity#onCreate} and
 * reached through {@link BackupHost}; other code starts flows with {@link BackupFlows}.
 *
 * <h2>Export</h2>
 * {@link BackupPasswordSheet} (EXPORT) &rarr; {@link #onExportPasswordChosen} &rarr; "save file"
 * picker ({@code CreateDocument("application/octet-stream")}, suggested name
 * {@code DigitalDiary-yyyy-MM-dd.ddbackup}) &rarr; {@link BackupViewModel#runExport}: encrypt,
 * write, read back and verify (a failed verification deletes the file).
 *
 * <h2>Import</h2>
 * "open file" picker ({@code OpenDocument("*&#47;*")}) &rarr; {@link BackupViewModel#readImportFile}
 * &rarr; encrypted: {@link BackupPasswordSheet} (IMPORT; a wrong password keeps it open) / older
 * plain CSV or {@code ==>>} file: {@link BackupConfirmDialog} &rarr; rows are added with
 * {@link DiaryRepository#importEntries} ("N added, M already present").
 *
 * <p>All UI is driven by {@link BackupViewModel#getState()}, so it is restored correctly after a
 * rotation. Messages are toasts on the application context. Picker launches go through
 * {@link AppLock#launchExternal}, and every picker result first calls
 * {@link AppLock#cancelSkipNextLock()}.
 *
 * <p>Must be constructed during the Activity's {@code onCreate} (it registers Activity-result
 * launchers, which is only allowed before the Activity is STARTED).
 */
public final class BackupController {

  static final String TAG_PASSWORD = "backup.password";
  static final String TAG_CONFIRM = "backup.confirm";
  static final String TAG_PROGRESS = "backup.progress";

  /** Extension of encrypted backups. */
  static final String FILE_EXTENSION = ".ddbackup";

  private final FragmentActivity mActivity;
  private final Context mAppContext;
  private final BackupViewModel mModel;
  private final ActivityResultLauncher<String> mCreateDocument;
  private final ActivityResultLauncher<String[]> mOpenDocument;

  /** Must be called from the host Activity's {@code onCreate} (registers result launchers). */
  public BackupController(@NonNull FragmentActivity activity) {
    mActivity = activity;
    mAppContext = activity.getApplicationContext();
    mModel = new ViewModelProvider(activity).get(BackupViewModel.class);
    mCreateDocument = activity.registerForActivityResult(
        new ActivityResultContracts.CreateDocument("application/octet-stream"),
        this::onExportLocationChosen);
    mOpenDocument = activity.registerForActivityResult(
        new ActivityResultContracts.OpenDocument(), this::onImportFileChosen);
    mModel.getState().observe(activity, this::onStateChanged);
    mModel.getMessage().observe(activity, this::onMessage);
  }

  /** Starts the export flow: password sheet, then the "save file" picker. */
  @MainThread
  public void startExport() {
    if (mModel.isBusy()) {
      toast(mAppContext.getString(R.string.backup_busy));
      return;
    }
    show(BackupPasswordSheet.newExport(), TAG_PASSWORD);
  }

  /** Starts the import flow: the "open file" picker first. */
  @MainThread
  public void startImport() {
    if (mModel.isBusy()) {
      toast(mAppContext.getString(R.string.backup_busy));
      return;
    }
    if (!AppLock.launchExternal(() -> mOpenDocument.launch(new String[]{"*/*"}))) {
      toast(mAppContext.getString(R.string.backup_error_no_picker));
    }
  }

  /** Called by {@link BackupPasswordSheet} (EXPORT); takes ownership of {@code password}. */
  @MainThread
  void onExportPasswordChosen(@NonNull char[] password) {
    mModel.setExportPassword(password);
    String name = suggestedFileName(new Date());
    if (!AppLock.launchExternal(() -> mCreateDocument.launch(name))) {
      mModel.cancelExport();
      toast(mAppContext.getString(R.string.backup_error_no_picker));
    }
  }

  /** @return e.g. {@code DigitalDiary-2026-12-20.ddbackup} */
  @NonNull
  static String suggestedFileName(@NonNull Date date) {
    return "DigitalDiary-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date) + FILE_EXTENSION;
  }

  private void onExportLocationChosen(@Nullable Uri uri) {
    // The picker may return before ProcessLifecycleOwner noticed the app had stopped.
    AppLock.cancelSkipNextLock();
    if (uri == null) {
      mModel.cancelExport();
    } else {
      mModel.runExport(uri);
    }
  }

  private void onImportFileChosen(@Nullable Uri uri) {
    AppLock.cancelSkipNextLock();
    if (uri != null) mModel.readImportFile(uri);
  }

  /** Shows whichever sheet or dialog the current state needs (each dismisses itself later). */
  private void onStateChanged(@Nullable BackupViewModel.State state) {
    if (state == null) return;
    switch (state) {
      case EXPORTING:
      case READING:
      case IMPORTING:
        show(new BackupProgressDialog(), TAG_PROGRESS);
        break;
      case AWAITING_PASSWORD:
        show(BackupPasswordSheet.newImport(), TAG_PASSWORD);
        break;
      case AWAITING_CONFIRM:
        show(BackupConfirmDialog.newInstance(mModel.getPlainEntryCount()), TAG_CONFIRM);
        break;
      default:
        break;
    }
  }

  private void onMessage(@Nullable BackupViewModel.Message message) {
    if (message == null || !message.consume()) return;
    String text = message.plural != 0
        ? mAppContext.getResources().getQuantityString(message.plural, message.quantity, message.args)
        : mAppContext.getString(message.text, message.args);
    toast(text);
  }

  private void show(DialogFragment fragment, String tag) {
    FragmentManager fm = mActivity.getSupportFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(tag) != null) return;
    fragment.show(fm, tag);
  }

  private void toast(String text) {
    Toast.makeText(mAppContext, text, Toast.LENGTH_LONG).show();
  }
}
