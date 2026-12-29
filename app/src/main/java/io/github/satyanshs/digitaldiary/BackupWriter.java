package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.SyncFailedException;
import java.util.List;

/**
 * Writes an encrypted backup file and reads it back before it counts as done. The export
 * ({@link BackupViewModel}) and the automatic backup ({@link AutoBackup}) both use it, so their
 * files are the same.
 */
final class BackupWriter {

  private BackupWriter() {}

  /**
   * Deletes the file if writing or checking it fails, so no broken backup is left behind.
   *
   * @throws BackupException {@code VERIFY_FAILED} if the file isn't what was written
   */
  @WorkerThread
  static void writeAndVerify(@NonNull BackupTarget file, @NonNull List<DiaryEntry> entries,
                             @NonNull char[] password) throws Exception {
    writeAndVerify(file, entries, password, BackupCrypto.DEFAULT_ITERATIONS);
  }

  @VisibleForTesting
  static void writeAndVerify(@NonNull BackupTarget file, @NonNull List<DiaryEntry> entries,
                             @NonNull char[] password, int iterations) throws Exception {
    BackupCrypto.Sealed sealed = BackupFiles.createEncrypted(entries, password, iterations);
    try {
      try (OutputStream out = file.openOutput()) {
        out.write(sealed.file);
        out.flush();
        sync(out);
      }
      List<DiaryEntry> check;
      try (InputStream in = file.openInput()) {
        byte[] written = BackupFiles.readAll(in, BackupFiles.MAX_FILE_BYTES);
        check = BackupFiles.readEncrypted(written, sealed.keys);
      } catch (BackupException | IOException e) {
        throw new BackupException(BackupException.Reason.VERIFY_FAILED, "Verification failed", e);
      }
      if (check.size() != entries.size()) {
        throw new BackupException(BackupException.Reason.VERIFY_FAILED, "Row count differs");
      }
    } catch (Exception e) {
      file.delete();
      throw e;
    } finally {
      sealed.keys.wipe();
    }
  }

  /** Has Android write the file to the storage now: an older backup may be deleted next. */
  private static void sync(@NonNull OutputStream out) throws IOException {
    if (!(out instanceof FileOutputStream)) return;
    try {
      ((FileOutputStream) out).getFD().sync();
    } catch (SyncFailedException e) {
      // Not a real file but a pipe to another app, such as one for a cloud.
    }
  }
}
