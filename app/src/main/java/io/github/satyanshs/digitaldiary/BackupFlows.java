package io.github.satyanshs.digitaldiary;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;

/**
 * Public entry points for backup UI. The UI team calls only these (e.g. from Settings); the
 * security/backup team owns everything behind them.
 *
 * <p>The activity must implement {@link BackupHost} ({@link MainActivity} does).
 */
public final class BackupFlows {

  private BackupFlows() {}

  /** Password + confirm, then the system "save file" picker, then encrypt + write + verify. */
  @MainThread
  public static void startExport(@NonNull FragmentActivity activity) {
    host(activity).getBackupController().startExport();
  }

  /**
   * System "open file" picker, then a password prompt (encrypted file) or an "unencrypted
   * older backup" confirmation (plain CSV / legacy file), then import and a result message.
   */
  @MainThread
  public static void startImport(@NonNull FragmentActivity activity) {
    host(activity).getBackupController().startImport();
  }

  private static BackupHost host(FragmentActivity activity) {
    if (!(activity instanceof BackupHost)) {
      throw new IllegalStateException(activity.getClass().getSimpleName() + " must implement BackupHost");
    }
    return (BackupHost) activity;
  }
}
