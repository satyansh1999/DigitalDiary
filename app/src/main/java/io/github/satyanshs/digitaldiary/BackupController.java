package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;

/**
 * Owns the encrypted export/import flows (system file pickers, password dialogs, progress,
 * results). Created once in {@link MainActivity#onCreate} via {@link BackupHost}.
 *
 * <p>STUB: the security/backup team implements this. Other code should use {@link BackupFlows}.
 */
public final class BackupController {

  private final FragmentActivity mActivity;

  /** Must be called from the host Activity's {@code onCreate} (registers result launchers). */
  public BackupController(@NonNull FragmentActivity activity) {
    mActivity = activity;
  }

  /** Starts the export flow (STUB). */
  public void startExport() {
  }

  /** Starts the import flow (STUB). */
  public void startImport() {
  }
}
