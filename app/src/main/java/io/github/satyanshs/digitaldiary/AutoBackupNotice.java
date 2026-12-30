package io.github.satyanshs.digitaldiary;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;

/**
 * Tells on the home screen that automatic backups fail, once each time the app is opened until
 * they work again. Only inside the unlocked app, never as a notification.
 */
final class AutoBackupNotice {

  private AutoBackupNotice() {}

  /**
   * Shows the message if there is something to tell.
   *
   * @param home the home screen, which must be the current one
   * @return whether the automatic backup is on; the reminder to export a backup isn't needed then
   */
  static boolean show(@NonNull FragmentActivity activity, @NonNull Fragment home,
                      @NonNull View parent, int duration) {
    AutoBackupViewModel model = model(activity);
    AutoBackup.State state = model.current();
    if (!state.enabled) return false;
    if (state.running || state.problem == model.toldProblem) return true;
    model.toldProblem = state.problem;
    if (state.problem == null) return true;
    NavHelper.snackbar(home, parent, activity.getString(state.problem.text), duration)
        .setAction(R.string.auto_backup_show, v -> {
          if (NavHelper.navigate(home, MonthFragmentDirections.openSettingsAction())) {
            NavHelper.navigate(home, SettingsFragmentDirections.openAutoBackupAction());
          }
        })
        .show();
    return true;
  }

  /** The app was locked: the next time it is opened, the user is told again. */
  static void reset(@NonNull FragmentActivity activity) {
    model(activity).toldProblem = null;
  }

  @NonNull
  private static AutoBackupViewModel model(@NonNull FragmentActivity activity) {
    return new ViewModelProvider(activity).get(AutoBackupViewModel.class);
  }
}
