package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

/**
 * Why a backup file could not be read or written (pure Java). Each {@link Reason} has its own
 * user-facing message in {@link BackupController}.
 */
public final class BackupException extends Exception {

  public enum Reason {
    /** Neither an encrypted {@code .ddbackup} nor an older plain CSV / {@code ==>>} backup. */
    NOT_A_BACKUP,
    /** Encrypted backup, but the password-check value did not match. */
    WRONG_PASSWORD,
    /** Encrypted backup that is truncated or was modified (authentication failed). */
    DAMAGED,
    /** Encrypted backup from a newer app version (unknown version, flags, KDF or cipher). */
    UNSUPPORTED_VERSION,
    /** Larger than {@link BackupFiles#MAX_FILE_BYTES} (or decompresses past the payload cap). */
    TOO_LARGE,
    /** The file written during export could not be read back and decrypted. */
    VERIFY_FAILED
  }

  @NonNull private final Reason mReason;

  public BackupException(@NonNull Reason reason, @NonNull String message) {
    super(message);
    mReason = reason;
  }

  public BackupException(@NonNull Reason reason, @NonNull String message, @NonNull Throwable cause) {
    super(message, cause);
    mReason = reason;
  }

  @NonNull
  public Reason getReason() {
    return mReason;
  }
}
