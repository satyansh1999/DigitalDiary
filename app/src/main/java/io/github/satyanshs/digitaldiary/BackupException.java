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
    VERIFY_FAILED,
    /**
     * A row's title or text is longer than {@link DiaryEntry#MAX_TITLE_LENGTH} /
     * {@link DiaryEntry#MAX_TEXT_LENGTH}; {@link #getDetail()} is its date.
     */
    ENTRY_TOO_LONG,
    /** A day entry's date does not exist (e.g. 31 February); {@link #getDetail()} is that date. */
    INVALID_DATE
  }

  @NonNull private final Reason mReason;
  /** Safe-to-show detail (a date like {@code 2021-02-31}), never diary text; empty if none. */
  @NonNull private final String mDetail;

  public BackupException(@NonNull Reason reason, @NonNull String message) {
    super(message);
    mReason = reason;
    mDetail = "";
  }

  public BackupException(@NonNull Reason reason, @NonNull String message, @NonNull Throwable cause) {
    super(message, cause);
    mReason = reason;
    mDetail = "";
  }

  /** @param detail shown to the user (e.g. the date of the offending entry); never diary text */
  public BackupException(@NonNull Reason reason, @NonNull String message, @NonNull String detail) {
    super(message);
    mReason = reason;
    mDetail = detail;
  }

  /** @return a detail for the user's message (e.g. a date), or an empty string. */
  @NonNull
  public String getDetail() {
    return mDetail;
  }

  @NonNull
  public Reason getReason() {
    return mReason;
  }
}
