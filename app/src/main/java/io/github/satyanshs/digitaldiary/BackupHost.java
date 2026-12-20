package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

/**
 * Implemented by the Activity that hosts backup flows ({@link MainActivity}). The
 * {@link BackupController} must be created in the Activity's {@code onCreate}, because it
 * registers Activity-result launchers, which must happen before the Activity is STARTED.
 */
public interface BackupHost {
  @NonNull
  BackupController getBackupController();
}
