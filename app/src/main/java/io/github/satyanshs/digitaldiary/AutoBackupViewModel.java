package io.github.satyanshs.digitaldiary;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

/**
 * Changes the automatic backup and says how it went. Belongs to the activity, because the first
 * backup may take longer than the user stays on the screen and the password comes from a sheet.
 */
public class AutoBackupViewModel extends ViewModel {
  private final AutoBackup mBackup = AutoBackup.getInstance();

  /** True while a change that the user has made is carried out. */
  final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
  /** Text to show once ({@link AutoBackupFragment}); set back to null then. */
  final MutableLiveData<Integer> message = new MutableLiveData<>();
  /** The problem that the user has seen since the app was opened ({@link AutoBackupNotice}). */
  @Nullable AutoBackup.Problem toldProblem;

  @NonNull
  LiveData<AutoBackup.State> getState() {
    return mBackup.getState();
  }

  @NonNull
  AutoBackup.State current() {
    return mBackup.current();
  }

  boolean isBusy() {
    return current().running || Boolean.TRUE.equals(busy.getValue());
  }

  /** @param password is wiped */
  void turnOn(@NonNull Uri folder, @NonNull char[] password) {
    mBackup.turnOn(folder, password,
        report(R.string.auto_backup_turned_on, R.string.auto_backup_turned_on_empty));
  }

  void turnOff() {
    mBackup.turnOff(report(R.string.auto_backup_turned_off, R.string.auto_backup_turned_off));
  }

  void setFolder(@NonNull Uri folder) {
    mBackup.setFolder(folder, report(R.string.auto_backup_made, R.string.auto_backup_diary_empty));
  }

  void setFrequency(@NonNull BackupFrequency frequency) {
    mBackup.setFrequency(frequency, report(0, 0));
  }

  /** @param password is wiped */
  void setPassword(@NonNull char[] password) {
    mBackup.setPassword(password,
        report(R.string.auto_backup_password_changed, R.string.auto_backup_password_changed));
  }

  void backUpNow() {
    mBackup.backUpNow(report(R.string.auto_backup_made, R.string.auto_backup_diary_empty));
  }

  /**
   * @param done  what to say when it worked, or 0 for nothing
   * @param empty what to say when no backup was made because the diary is empty
   */
  @NonNull
  private DiaryRepository.ResultCallback<AutoBackup.State> report(@StringRes int done,
                                                                  @StringRes int empty) {
    busy.setValue(true);
    return new DiaryRepository.ResultCallback<AutoBackup.State>() {
      @Override
      public void onSuccess(AutoBackup.State state) {
        busy.setValue(false);
        int text = done == 0 ? 0 : state.problem != null ? state.problem.text
            : state.diaryEmpty ? empty : done;
        if (text != 0) message.setValue(text);
      }

      @Override
      public void onError(Exception e) {
        busy.setValue(false);
        message.setValue(AutoBackup.describeFailure(e));
      }
    };
  }
}
