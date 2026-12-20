package io.github.satyanshs.digitaldiary;

import android.app.Application;
import android.content.ContentResolver;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.PluralsRes;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;

/**
 * State and background work of the backup flows, scoped to the host Activity so it survives
 * rotation (and the Activity being recreated while a system file picker is open). The UI pieces
 * ({@link BackupController}, {@link BackupPasswordSheet}, {@link BackupConfirmDialog},
 * {@link BackupProgressDialog}) only observe {@link #getState()} and call the methods here.
 *
 * <p>Secrets: the export password is held as a {@code char[]} from the password sheet until the
 * export finishes, then wiped; the import password only for the duration of the decryption. If
 * the process dies while the picker is open, the password is gone: the export is abandoned with
 * "The backup was interrupted" and the file the picker created is deleted.
 *
 * <p>A verified export records its time in {@link PrivacyPrefs#setLastBackupAt(long)}.
 *
 * <p>Threading: reading/decrypting runs on {@link SecurityExecutor}; the database part of export
 * and import (and the export's encryption, which needs the rows) runs on the repository executor
 * via {@link DiaryRepository#exportEntries} / {@link DiaryRepository#importEntries}. Results come
 * back on the main thread.
 */
public class BackupViewModel extends AndroidViewModel {

  /** Where the flow is. Anything but {@link #IDLE} means a backup operation is in progress. */
  public enum State {
    IDLE,
    /** Export password chosen; the "save file" picker is open. */
    AWAITING_EXPORT_LOCATION,
    /** Encrypting, writing and verifying the export (progress dialog). */
    EXPORTING,
    /** Reading the chosen import file (progress dialog). */
    READING,
    /** Encrypted import file read; waiting for its password (password sheet). */
    AWAITING_PASSWORD,
    /** Decrypting with the entered password (progress inside the password sheet). */
    DECRYPTING,
    /** The password was wrong; the sheet stays open with an inline error. */
    WRONG_PASSWORD,
    /** Older unencrypted file parsed; waiting for "import it?" (confirm dialog). */
    AWAITING_CONFIRM,
    /** Writing imported rows to the database (progress dialog). */
    IMPORTING
  }

  /** A one-shot message for the user (consumed once shown). */
  static final class Message {
    @StringRes final int text;
    @PluralsRes final int plural;
    final int quantity;
    @NonNull final Object[] args;
    private boolean mConsumed;

    private Message(int text, int plural, int quantity, @NonNull Object[] args) {
      this.text = text;
      this.plural = plural;
      this.quantity = quantity;
      this.args = args;
    }

    static Message text(@StringRes int text, Object... args) {
      return new Message(text, 0, 0, args);
    }

    static Message plural(@PluralsRes int plural, int quantity) {
      return new Message(0, plural, quantity, new Object[]{quantity});
    }

    /** @return true the first time only. */
    boolean consume() {
      if (mConsumed) return false;
      mConsumed = true;
      return true;
    }
  }

  private final MutableLiveData<State> mState = new MutableLiveData<>(State.IDLE);
  private final MutableLiveData<Message> mMessage = new MutableLiveData<>();

  @Nullable private char[] mExportPassword;
  @Nullable private byte[] mImportFile;
  @Nullable private List<DiaryEntry> mPlainEntries;

  public BackupViewModel(@NonNull Application application) {
    super(application);
  }

  @NonNull
  LiveData<State> getState() {
    return mState;
  }

  @NonNull
  LiveData<Message> getMessage() {
    return mMessage;
  }

  boolean isBusy() {
    return mState.getValue() != State.IDLE;
  }

  /**
   * Number of day entries in the pending unencrypted file, for the confirm dialog. Month (folder)
   * rows are not counted, since the dialog says "entries".
   */
  int getPlainEntryCount() {
    if (mPlainEntries == null) return 0;
    int count = 0;
    for (DiaryEntry row : mPlainEntries) {
      if (!DiaryEntry.FOLDER_GROUP.equals(row.getGroup())) count++;
    }
    return count;
  }

  // --- Export ----------------------------------------------------------------------------------

  /** Keeps the chosen password (takes ownership of the array) while the picker is open. */
  @MainThread
  void setExportPassword(@NonNull char[] password) {
    clearExportPassword();
    mExportPassword = password;
    mState.setValue(State.AWAITING_EXPORT_LOCATION);
  }

  /** Abandons an export before it started (picker cancelled or unavailable). */
  @MainThread
  void cancelExport() {
    clearExportPassword();
    mState.setValue(State.IDLE);
  }

  /** Encrypts all rows, writes them to {@code uri}, reads the file back and verifies it. */
  @MainThread
  void runExport(@NonNull Uri uri) {
    final ContentResolver resolver = getApplication().getContentResolver();
    final char[] password = mExportPassword;
    mExportPassword = null;
    if (password == null) {
      // Process death while the picker was open: the password is gone (it is never saved).
      SecurityExecutor.execute(() -> deleteQuietly(resolver, uri), new SecurityExecutor.Callback<Boolean>() {
        @Override
        public void onSuccess(Boolean result) {}

        @Override
        public void onError(@NonNull Exception e) {}
      });
      finish(Message.text(R.string.backup_error_interrupted));
      return;
    }
    mState.setValue(State.EXPORTING);
    DiaryRepository.getInstance().exportEntries(entries -> {
      try {
        writeAndVerify(resolver, uri, entries, password);
      } finally {
        Arrays.fill(password, '\0');
      }
    }, new DiaryRepository.ResultCallback<Integer>() {
      @Override
      public void onSuccess(Integer count) {
        // The file was written and read back successfully: remember when (backup reminder).
        PrivacyPrefs.get(getApplication()).setLastBackupAt(System.currentTimeMillis());
        finish(Message.plural(R.plurals.backup_export_done, count));
      }

      @Override
      public void onError(Exception e) {
        Arrays.fill(password, '\0');
        finish(messageFor(e, R.string.backup_error_write));
      }
    });
  }

  @WorkerThread
  private static void writeAndVerify(ContentResolver resolver, Uri uri, List<DiaryEntry> entries,
                                     char[] password) throws Exception {
    BackupCrypto.Sealed sealed = BackupFiles.createEncrypted(entries, password);
    try {
      try (OutputStream out = openForWrite(resolver, uri)) {
        out.write(sealed.file);
      }
      List<DiaryEntry> check;
      try (InputStream in = resolver.openInputStream(uri)) {
        if (in == null) throw new IOException("Cannot reopen " + uri);
        byte[] written = BackupFiles.readAll(in, BackupFiles.MAX_FILE_BYTES);
        check = BackupFiles.readEncrypted(written, sealed.keys);
      } catch (BackupException | IOException e) {
        throw new BackupException(BackupException.Reason.VERIFY_FAILED, "Verification failed", e);
      }
      if (check.size() != entries.size()) {
        throw new BackupException(BackupException.Reason.VERIFY_FAILED, "Row count differs");
      }
    } catch (Exception e) {
      deleteQuietly(resolver, uri); // don't leave a broken or empty backup behind
      throw e;
    } finally {
      sealed.keys.wipe();
    }
  }

  /** "wt" (truncate) where supported, else "w" (a freshly created document is empty anyway). */
  private static OutputStream openForWrite(ContentResolver resolver, Uri uri) throws IOException {
    OutputStream out;
    try {
      out = resolver.openOutputStream(uri, "wt");
    } catch (FileNotFoundException | IllegalArgumentException | UnsupportedOperationException e) {
      out = resolver.openOutputStream(uri, "w");
    }
    if (out == null) throw new IOException("Cannot open " + uri);
    return out;
  }

  private static boolean deleteQuietly(ContentResolver resolver, Uri uri) {
    try {
      return DocumentsContract.deleteDocument(resolver, uri);
    } catch (Exception e) {
      return false;
    }
  }

  // --- Import ----------------------------------------------------------------------------------

  /** Reads the chosen file and decides between the password sheet and the plain-file dialog. */
  @MainThread
  void readImportFile(@NonNull Uri uri) {
    final ContentResolver resolver = getApplication().getContentResolver();
    mState.setValue(State.READING);
    SecurityExecutor.execute(() -> {
      byte[] data;
      try (InputStream in = resolver.openInputStream(uri)) {
        if (in == null) throw new IOException("Cannot open " + uri);
        data = BackupFiles.readAll(in, BackupFiles.MAX_FILE_BYTES);
      }
      if (BackupFiles.isEncrypted(data)) return data;
      List<DiaryEntry> rows = BackupFiles.readPlain(data);
      DiaryBackup.checkImportable(rows); // before "Import N entries?": fail early and clearly
      return rows;
    }, new SecurityExecutor.Callback<Object>() {
      @Override
      @SuppressWarnings("unchecked")
      public void onSuccess(Object result) {
        if (result instanceof byte[]) {
          mImportFile = (byte[]) result;
          mState.setValue(State.AWAITING_PASSWORD);
        } else {
          mPlainEntries = (List<DiaryEntry>) result;
          mState.setValue(State.AWAITING_CONFIRM);
        }
      }

      @Override
      public void onError(@NonNull Exception e) {
        finish(messageFor(e, R.string.backup_error_read));
      }
    });
  }

  /** Decrypts the pending file with {@code password} (wiped afterwards) and imports it. */
  @MainThread
  void submitImportPassword(@NonNull char[] password) {
    State state = mState.getValue();
    final byte[] file = mImportFile;
    if (file == null || (state != State.AWAITING_PASSWORD && state != State.WRONG_PASSWORD)) {
      Arrays.fill(password, '\0');
      return;
    }
    mState.setValue(State.DECRYPTING);
    SecurityExecutor.execute(() -> {
      try {
        List<DiaryEntry> rows = BackupFiles.readEncrypted(file, password);
        DiaryBackup.checkImportable(rows);
        return rows;
      } finally {
        Arrays.fill(password, '\0');
      }
    }, new SecurityExecutor.Callback<List<DiaryEntry>>() {
      @Override
      public void onSuccess(List<DiaryEntry> entries) {
        mImportFile = null;
        importIntoDatabase(entries);
      }

      @Override
      public void onError(@NonNull Exception e) {
        if (e instanceof BackupException
            && ((BackupException) e).getReason() == BackupException.Reason.WRONG_PASSWORD) {
          mState.setValue(State.WRONG_PASSWORD);
        } else {
          mImportFile = null;
          finish(messageFor(e, R.string.backup_error_import));
        }
      }
    });
  }

  /** "Import" in the unencrypted-file dialog. */
  @MainThread
  void confirmPlainImport() {
    List<DiaryEntry> entries = mPlainEntries;
    mPlainEntries = null;
    if (entries == null || mState.getValue() != State.AWAITING_CONFIRM) {
      cancelImport();
      return;
    }
    importIntoDatabase(entries);
  }

  /** Abandons a pending import (sheet or dialog cancelled). */
  @MainThread
  void cancelImport() {
    mImportFile = null;
    mPlainEntries = null;
    State state = mState.getValue();
    if (state == State.AWAITING_PASSWORD || state == State.WRONG_PASSWORD
        || state == State.AWAITING_CONFIRM) {
      mState.setValue(State.IDLE);
    }
  }

  private void importIntoDatabase(List<DiaryEntry> entries) {
    mState.setValue(State.IMPORTING);
    DiaryRepository.getInstance().importEntries(() -> entries,
        new DiaryRepository.ResultCallback<DiaryRepository.ImportResult>() {
          @Override
          public void onSuccess(DiaryRepository.ImportResult result) {
            if (result.monthsMerged > 0) {
              finish(Message.text(R.string.backup_import_done_merged, result.added,
                  result.skipped, result.monthsMerged));
            } else {
              finish(Message.text(R.string.backup_import_done, result.added, result.skipped));
            }
          }

          @Override
          public void onError(Exception e) {
            finish(Message.text(R.string.backup_error_import));
          }
        });
  }

  // ---------------------------------------------------------------------------------------------

  private void finish(@NonNull Message message) {
    mState.setValue(State.IDLE);
    mMessage.setValue(message);
  }

  /** Maps a failure to the message shown to the user. */
  private static Message messageFor(Exception e, @StringRes int fallback) {
    if (e instanceof BackupException) {
      switch (((BackupException) e).getReason()) {
        case NOT_A_BACKUP:
          return Message.text(R.string.backup_error_not_backup);
        case WRONG_PASSWORD:
          return Message.text(R.string.backup_wrong_password);
        case DAMAGED:
          return Message.text(R.string.backup_error_damaged);
        case UNSUPPORTED_VERSION:
          return Message.text(R.string.backup_error_newer);
        case TOO_LARGE:
          return Message.text(R.string.backup_error_too_large);
        case VERIFY_FAILED:
          return Message.text(R.string.backup_error_verify);
        case ENTRY_TOO_LONG:
          java.text.NumberFormat n = java.text.NumberFormat.getIntegerInstance();
          return Message.text(R.string.backup_error_entry_too_long,
              ((BackupException) e).getDetail(),
              n.format(DiaryEntry.MAX_TITLE_LENGTH), n.format(DiaryEntry.MAX_TEXT_LENGTH));
        case INVALID_DATE:
          return Message.text(R.string.backup_error_invalid_date,
              ((BackupException) e).getDetail());
      }
    }
    return Message.text(fallback);
  }

  private void clearExportPassword() {
    if (mExportPassword != null) Arrays.fill(mExportPassword, '\0');
    mExportPassword = null;
  }

  @Override
  protected void onCleared() {
    clearExportPassword();
    mImportFile = null;
    mPlainEntries = null;
  }
}
