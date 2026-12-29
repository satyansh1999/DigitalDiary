package io.github.satyanshs.digitaldiary;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteFullException;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.system.ErrnoException;
import android.system.OsConstants;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The automatic backup to a folder on the phone, off until the user turns it on
 * ({@link AutoBackupFragment}). {@link Upkeep} calls {@link #runIfDue} when the app is opened and
 * in the background, also while the app is locked: that needs no PIN and shows nothing.
 *
 * <p>The files are the same as those of an export ({@link BackupWriter}) and are read back before
 * they count. {@link OwnBackups} keeps the newest few. A diary without entries is not backed up,
 * so that an emptied diary can't push out the backups of the full one.
 *
 * <p>Everything slow runs on one thread of its own, so two automatic backups never overlap and
 * saving an entry never waits for one. Nothing is logged.
 */
// ApplySharedPref: on the backup thread, and it must be stored before going on.
// StaticFieldLeak: it is the application's context.
@SuppressLint({"ApplySharedPref", "StaticFieldLeak"})
final class AutoBackup {

  /** Why the last backup failed. The names are stored: never change them. */
  enum Problem {
    /** The folder is gone, or the app may no longer use it. The user has to choose one again. */
    FOLDER_LOST(R.string.auto_backup_folder_lost),
    /** The stored password cannot be read. The user has to enter one again. */
    PASSWORD_LOST(R.string.auto_backup_password_lost),
    STORAGE_FULL(R.string.auto_backup_storage_full),
    /** The file could not be read again, or is not what was written. */
    CHECK_FAILED(R.string.auto_backup_check_failed),
    FAILED(R.string.auto_backup_failed);

    /** A sentence for the user. */
    @StringRes final int text;

    Problem(@StringRes int text) {
      this.text = text;
    }
  }

  /** Everything that the screens show. */
  static final class State {
    final boolean enabled;
    /** Null if none has been chosen. */
    @Nullable final Uri folder;
    /** The name of the folder, or "". */
    @NonNull final String folderName;
    @NonNull final BackupFrequency frequency;
    /** The last backup that was complete, epoch millis, or 0. */
    final long lastSuccess;
    /** What went wrong with the last one; null if it was complete. */
    @Nullable final Problem problem;
    /** When {@link #problem} came up last, epoch millis. */
    final long problemSince;
    /** How many of its files it remembers. */
    final int fileCount;
    final boolean running;
    /** The last run made no backup, because the diary has no entries. */
    final boolean diaryEmpty;

    private State(@NonNull SharedPreferences prefs, boolean running, boolean diaryEmpty) {
      enabled = prefs.getBoolean(ENABLED, false);
      String uri = prefs.getString(FOLDER, null);
      folder = uri == null ? null : Uri.parse(uri);
      folderName = prefs.getString(FOLDER_NAME, "");
      frequency = BackupFrequency.fromKey(prefs.getString(FREQUENCY, null));
      lastSuccess = prefs.getLong(LAST_SUCCESS, 0);
      Problem current = null;
      for (Problem p : Problem.values()) {
        if (p.name().equals(prefs.getString(PROBLEM, null))) current = p;
      }
      problem = current;
      problemSince = prefs.getLong(PROBLEM_AT, 0);
      fileCount = new OwnBackups(store(prefs)).count();
      this.running = running;
      this.diaryEmpty = diaryEmpty;
    }
  }

  private static final String PREFS_NAME = "auto_backup";
  private static final String ENABLED = "enabled";
  private static final String FOLDER = "folder";
  private static final String FOLDER_NAME = "folder_name";
  private static final String FREQUENCY = "frequency";
  private static final String PASSWORD = "password";
  private static final String LAST_SUCCESS = "last_success";
  private static final String PROBLEM = "problem";
  private static final String PROBLEM_AT = "problem_at";
  private static final String FILES = "files";

  private static AutoBackup sInstance;

  private final Context mContext;
  private final DiaryRepository mRepository;
  /** Null before Android 6; see {@link #isSupported}. */
  @Nullable private final PasswordBox mPasswordBox;
  private final SharedPreferences mPrefs;
  private final ExecutorService mExecutor =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "DigitalDiary-backup"));
  private final Handler mMainThread = new Handler(Looper.getMainLooper());
  private final MutableLiveData<State> mState;
  /** Only used on the executor. */
  private boolean mDiaryEmpty;

  private AutoBackup(@NonNull Context context, @NonNull DiaryRepository repository) {
    mContext = context;
    mRepository = repository;
    mPasswordBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
        ? new PasswordBox(new PasswordBox.Keystore()) : null;
    mPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    mState = new MutableLiveData<>(new State(mPrefs, false, false));
  }

  /** Called once, when the app starts, after {@link DiaryRepository#init}. */
  static void init(@NonNull Context context) {
    if (sInstance == null) {
      sInstance = new AutoBackup(context.getApplicationContext(), DiaryRepository.getInstance());
    }
  }

  @NonNull
  static AutoBackup getInstance() {
    if (sInstance == null) throw new IllegalStateException("Call init first");
    return sInstance;
  }

  /** Android 5 has no safe place for the key that protects the stored password. */
  @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.M)
  static boolean isSupported() {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
  }

  // --- For the screens ---------------------------------------------------------------------------

  /** The settings, the last success and the last problem, again whenever something changes. */
  @NonNull
  LiveData<State> getState() {
    return mState;
  }

  /** The latest known state. */
  @NonNull
  State current() {
    State state = mState.getValue();
    return state != null ? state : state();
  }

  /**
   * Turns the automatic backup on and makes the first one. It stays turned on even if that fails;
   * {@link State#problem} of the result tells.
   *
   * @param folder   from {@code ActivityResultContracts.OpenDocumentTree}
   * @param password not empty; wiped when it has been stored
   */
  @MainThread
  void turnOn(@NonNull Uri folder, @NonNull char[] password,
              @NonNull DiaryRepository.ResultCallback<State> callback) {
    change(callback, () -> {
      SharedPreferences.Editor edit = mPrefs.edit().putString(PASSWORD, passwordBox().seal(password));
      useFolder(folder, edit);
      edit.putBoolean(ENABLED, true).commit();
      Upkeep.schedule(mContext);
      run();
    }, password);
  }

  /**
   * Turns the automatic backup off and forgets the password and the permission for the folder. The
   * files stay.
   */
  @MainThread
  void turnOff(@NonNull DiaryRepository.ResultCallback<State> callback) {
    change(callback, () -> {
      Uri folder = state().folder;
      mPrefs.edit().putBoolean(ENABLED, false).remove(PASSWORD).remove(PROBLEM)
          .remove(PROBLEM_AT).commit();
      passwordBox().destroy();
      if (folder != null) new SafBackupFolder(mContext, folder).releasePermission();
      Upkeep.cancel(mContext);
    }, null);
  }

  /**
   * Uses another folder, or the same one after its permission was lost, and makes a backup there.
   * The files in the old folder stay.
   */
  @MainThread
  void setFolder(@NonNull Uri folder, @NonNull DiaryRepository.ResultCallback<State> callback) {
    change(callback, () -> {
      SharedPreferences.Editor edit = mPrefs.edit();
      useFolder(folder, edit);
      edit.commit();
      run();
    }, null);
  }

  @MainThread
  void setFrequency(@NonNull BackupFrequency frequency,
                    @NonNull DiaryRepository.ResultCallback<State> callback) {
    change(callback, () -> mPrefs.edit().putString(FREQUENCY, frequency.key).commit(), null);
  }

  /**
   * Encrypts all further files with this password. Earlier ones keep theirs.
   *
   * @param password not empty; wiped when it has been stored
   */
  @MainThread
  void setPassword(@NonNull char[] password,
                   @NonNull DiaryRepository.ResultCallback<State> callback) {
    change(callback, () -> {
      SharedPreferences.Editor edit = mPrefs.edit().putString(PASSWORD, passwordBox().seal(password));
      boolean wasLost = state().problem == Problem.PASSWORD_LOST;
      if (wasLost) edit.remove(PROBLEM).remove(PROBLEM_AT);
      edit.commit();
      if (wasLost) run(); // backups have failed since, and it shows whether that is over
    }, password);
  }

  /** Makes a backup now, whether or not one is due. Does nothing if it is turned off. */
  @MainThread
  void backUpNow(@NonNull DiaryRepository.ResultCallback<State> callback) {
    change(callback, this::run, null);
  }

  private interface Work {
    void run() throws Exception;
  }

  /** @param secret wiped afterwards */
  private void change(@NonNull DiaryRepository.ResultCallback<State> callback, @NonNull Work work,
                      @Nullable char[] secret) {
    mExecutor.execute(() -> {
      Exception failure = null;
      try {
        work.run();
      } catch (Exception e) {
        failure = e;
      } finally {
        if (secret != null) Arrays.fill(secret, '\0');
      }
      State state = publish(false);
      Exception error = failure;
      mMainThread.post(() -> {
        if (error == null) callback.onSuccess(state);
        else callback.onError(error);
      });
    });
  }

  /** What to tell the user when {@code onError} is called: the settings were not changed. */
  @StringRes
  static int describeFailure(@NonNull Exception error) {
    return error instanceof BackupFolder.LostException ? R.string.auto_backup_folder_unusable
        : error instanceof GeneralSecurityException ? R.string.auto_backup_password_not_stored
        : R.string.auto_backup_not_changed;
  }

  @NonNull
  private PasswordBox passwordBox() throws GeneralSecurityException {
    if (mPasswordBox == null) throw new GeneralSecurityException("Needs Android 6");
    return mPasswordBox;
  }

  private void useFolder(@NonNull Uri uri, @NonNull SharedPreferences.Editor edit)
      throws IOException {
    SafBackupFolder folder = new SafBackupFolder(mContext, uri);
    folder.keepPermission();
    Uri old = state().folder;
    edit.putString(FOLDER_NAME, folder.check()).putString(FOLDER, uri.toString())
        .remove(PROBLEM).remove(PROBLEM_AT);
    if (old != null && !old.equals(uri)) {
      new SafBackupFolder(mContext, old).releasePermission();
      edit.remove(FILES);
    }
  }

  @NonNull
  private State state() {
    return new State(mPrefs, false, false);
  }

  @NonNull
  private State publish(boolean running) {
    State state = new State(mPrefs, running, mDiaryEmpty);
    mState.postValue(state);
    return state;
  }

  @NonNull
  private static OwnBackups.Store store(@NonNull SharedPreferences prefs) {
    return new OwnBackups.Store() {
      @Nullable
      @Override
      public String read() {
        return prefs.getString(FILES, null);
      }

      @Override
      public void write(@NonNull String files) throws IOException {
        if (!prefs.edit().putString(FILES, files).commit()) {
          throw new IOException("Cannot store the settings");
        }
      }
    };
  }

  // --- For the background work -------------------------------------------------------------------

  boolean isEnabled() {
    return mPrefs.getBoolean(ENABLED, false);
  }

  /**
   * Makes a backup if one is due. If none is due, still notices when the folder is lost, so that
   * the user learns of it before a backup is missing.
   */
  void runIfDue() {
    if (isEnabled()) mExecutor.execute(this::runIfDueNow);
  }

  /** As {@link #runIfDue}, and waits until it is done. */
  @WorkerThread
  void runIfDueAndWait() throws InterruptedException {
    if (!isEnabled()) return;
    try {
      mExecutor.submit(this::runIfDueNow).get();
    } catch (ExecutionException e) {
      throw new IllegalStateException(e.getCause());
    }
  }

  @WorkerThread
  private void runIfDueNow() {
    State state = state();
    if (!state.enabled) return;
    if (state.frequency.isDue(state.lastSuccess, System.currentTimeMillis(), TimeZone.getDefault())) {
      run();
    } else {
      try {
        openFolder(state);
        // It may be back, for example because the memory card was put in again.
        if (state.problem == Problem.FOLDER_LOST) clearProblem();
      } catch (IOException e) {
        recordProblem(Problem.FOLDER_LOST);
      }
    }
    publish(false);
  }

  /** Makes a backup and records how it went. */
  @WorkerThread
  private void run() {
    State state = state();
    if (!state.enabled) return;
    publish(true);
    mDiaryEmpty = false;
    char[] password = null;
    try {
      password = passwordBox().open(mPrefs.getString(PASSWORD, null));
      BackupFolder folder = openFolder(state);
      List<DiaryEntry> rows = mRepository.readAllNow();
      if (!hasEntries(rows)) {
        mDiaryEmpty = true;
        clearProblem();
        return;
      }
      OwnBackups files = new OwnBackups(store(mPrefs));
      long now = System.currentTimeMillis();
      files.write(folder, rows, password, new Date(now));
      mPrefs.edit().putLong(LAST_SUCCESS, now).remove(PROBLEM).remove(PROBLEM_AT).commit();
      PrivacyPrefs.get(mContext).setLastBackupAt(now);
      files.deleteOld(folder);
    } catch (Exception | OutOfMemoryError e) {
      recordProblem(describe(e));
    } finally {
      if (password != null) Arrays.fill(password, '\0');
    }
  }

  private static boolean hasEntries(@NonNull List<DiaryEntry> rows) {
    for (DiaryEntry row : rows) if (!row.isFolder()) return true;
    return false;
  }

  @NonNull
  private SafBackupFolder openFolder(@NonNull State state) throws IOException {
    if (state.folder == null) throw new BackupFolder.LostException(null);
    SafBackupFolder folder = new SafBackupFolder(mContext, state.folder);
    folder.check();
    return folder;
  }

  private void clearProblem() {
    mPrefs.edit().remove(PROBLEM).remove(PROBLEM_AT).commit();
  }

  private void recordProblem(@NonNull Problem problem) {
    mPrefs.edit().putString(PROBLEM, problem.name())
        .putLong(PROBLEM_AT, System.currentTimeMillis()).commit();
  }

  @NonNull
  private static Problem describe(@NonNull Throwable error) {
    if (error instanceof BackupFolder.LostException) return Problem.FOLDER_LOST;
    if (error instanceof GeneralSecurityException) return Problem.PASSWORD_LOST;
    if (error instanceof BackupException) return Problem.CHECK_FAILED;
    for (Throwable t = error; t != null; t = t.getCause()) {
      if (t instanceof SQLiteFullException) return Problem.STORAGE_FULL;
      if (t instanceof ErrnoException && ((ErrnoException) t).errno == OsConstants.ENOSPC) {
        return Problem.STORAGE_FULL;
      }
    }
    return Problem.FAILED;
  }
}
