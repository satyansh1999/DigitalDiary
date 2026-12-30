package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.snackbar.Snackbar;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;

/**
 * Settings &gt; Automatic backup ({@code res/xml/auto_backup.xml}). Turning it on asks for the
 * folder and then for a password ({@link BackupPasswordSheet}); turning it off and changing the
 * password ask for the PIN first. {@link AutoBackupViewModel} carries the changes out.
 */
public class AutoBackupFragment extends PreferenceFragmentCompat {
  private static final String REQUEST_TURN_OFF = "autoBackupTurnOff";
  private static final String REQUEST_PASSWORD = "autoBackupPassword";
  private static final String TAG_PASSWORD = "autoBackup.password";
  private static final String TAG_FREQUENCY = "autoBackup.frequency";

  private AutoBackupViewModel mModel;

  /** Starts in the folder used last, if there is one. */
  private final ActivityResultLauncher<Uri> mPickFolder = registerForActivityResult(
      new ActivityResultContracts.OpenDocumentTree(), folder -> {
        AppLock.cancelSkipNextLock();
        if (folder != null) onFolderPicked(folder);
      });

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mModel = new ViewModelProvider(requireActivity()).get(AutoBackupViewModel.class);
    // The answers of the PIN sheet (rotation-safe).
    FragmentManager fm = requireActivity().getSupportFragmentManager();
    fm.setFragmentResultListener(REQUEST_TURN_OFF, this, (key, result) -> {
      if (result.getBoolean(PinFlows.RESULT_OK)) mModel.turnOff();
    });
    fm.setFragmentResultListener(REQUEST_PASSWORD, this, (key, result) -> {
      if (result.getBoolean(PinFlows.RESULT_OK)) askForPassword(null);
    });
  }

  @Override
  public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
    setPreferencesFromResource(R.xml.auto_backup, rootKey);
    this.<SwitchPreferenceCompat>preference(R.string.pref_key_auto_enabled)
        .setOnPreferenceChangeListener((p, on) -> {
          if (Boolean.TRUE.equals(on)) {
            pickFolder();
          } else {
            PinFlows.requirePin(requireActivity(), REQUEST_TURN_OFF,
                getString(R.string.auto_backup_pin_turn_off));
          }
          return false; // the switch follows the state
        });
    onClick(R.string.pref_key_auto_now, this::backUpNow);
    onClick(R.string.pref_key_auto_folder, this::pickFolder);
    onClick(R.string.pref_key_auto_password, this::changePassword);
    onClick(R.string.pref_key_auto_problem, this::solveProblem);

    BackupFrequency[] frequencies = BackupFrequency.values();
    CharSequence[] labels = new CharSequence[frequencies.length];
    CharSequence[] keys = new CharSequence[frequencies.length];
    for (int i = 0; i < frequencies.length; i++) {
      labels[i] = getString(frequencies[i].label);
      keys[i] = frequencies[i].key;
    }
    ListPreference frequency = preference(R.string.pref_key_auto_frequency);
    frequency.setEntries(labels);
    frequency.setEntryValues(keys);
    frequency.setOnPreferenceChangeListener((p, key) -> {
      mModel.setFrequency(BackupFrequency.fromKey((String) key));
      return true;
    });
  }

  @Override
  public void onDisplayPreferenceDialog(@NonNull Preference preference) {
    FragmentManager fm = getChildFragmentManager();
    if (fm.findFragmentByTag(TAG_FREQUENCY) != null) return;
    SecureListPreferenceDialog.create(preference.getKey()).show(fm, TAG_FREQUENCY);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    // What happened while another screen was open is in the state.
    if (savedInstanceState == null) mModel.message.setValue(null);
    mModel.getState().observe(getViewLifecycleOwner(), state -> show());
    mModel.busy.observe(getViewLifecycleOwner(), busy -> show());
    mModel.message.observe(getViewLifecycleOwner(), message -> {
      if (message == null) return;
      mModel.message.setValue(null);
      NavHelper.snackbar(this, view, getString(message), Snackbar.LENGTH_LONG).show();
    });
  }

  // --- What the user does --------------------------------------------------------------------------

  private void pickFolder() {
    if (!AppLock.launchExternal(() -> mPickFolder.launch(mModel.current().folder))) {
      mModel.message.setValue(R.string.backup_error_no_picker);
    }
  }

  private void onFolderPicked(@NonNull Uri folder) {
    if (mModel.current().enabled) mModel.setFolder(folder);
    else askForPassword(folder);
  }

  private void changePassword() {
    PinFlows.requirePin(requireActivity(), REQUEST_PASSWORD,
        getString(R.string.auto_backup_pin_password));
  }

  /** @param folder to turn the automatic backup on with it, or null to change the password */
  private void askForPassword(@Nullable Uri folder) {
    FragmentManager fm = requireActivity().getSupportFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG_PASSWORD) != null) return;
    BackupPasswordSheet.newAutomatic(folder).show(fm, TAG_PASSWORD);
  }

  private void backUpNow() {
    if (!mModel.isBusy()) mModel.backUpNow();
  }

  private void solveProblem() {
    AutoBackup.Problem problem = mModel.current().problem;
    if (problem == AutoBackup.Problem.FOLDER_LOST) pickFolder();
    else if (problem == AutoBackup.Problem.PASSWORD_LOST) changePassword();
    else backUpNow();
  }

  // --- What is shown -------------------------------------------------------------------------------

  private void show() {
    AutoBackup.State state = mModel.current();
    boolean idle = !mModel.isBusy();
    this.<SwitchPreferenceCompat>preference(R.string.pref_key_auto_enabled).setChecked(state.enabled);
    this.<ListPreference>preference(R.string.pref_key_auto_frequency).setValue(state.frequency.key);
    for (int key : new int[] {R.string.pref_key_auto_enabled, R.string.pref_key_auto_now,
        R.string.pref_key_auto_frequency, R.string.pref_key_auto_folder,
        R.string.pref_key_auto_password, R.string.pref_key_auto_problem}) {
      preference(key).setEnabled(idle);
    }
    for (int key : new int[] {R.string.pref_key_auto_status, R.string.pref_key_auto_folder,
        R.string.pref_key_auto_password}) {
      preference(key).setVisible(state.enabled);
    }
    preference(R.string.pref_key_auto_folder).setSummary(state.folderName);
    preference(R.string.pref_key_auto_last).setSummary(
        state.running ? getString(R.string.auto_backup_running)
            : state.diaryEmpty ? getString(R.string.auto_backup_diary_empty)
            : state.lastSuccess == 0 ? getString(R.string.auto_backup_none_yet)
            : dateTime(state.lastSuccess));
    showProblem(state);
  }

  private void showProblem(@NonNull AutoBackup.State state) {
    AutoBackup.Problem problem = state.enabled ? state.problem : null;
    if (!state.running) mModel.toldProblem = problem;
    Preference row = preference(R.string.pref_key_auto_problem);
    row.setVisible(problem != null);
    if (problem == null) return;
    row.setTitle(problem.text);
    row.setSummary(getString(R.string.auto_backup_problem_since, dateTime(state.problemSince))
        + "\n" + getString(problem == AutoBackup.Problem.FOLDER_LOST
            ? R.string.auto_backup_choose_folder
            : problem == AutoBackup.Problem.PASSWORD_LOST ? R.string.auto_backup_enter_password
            : R.string.auto_backup_try_again));
  }

  /** One line for Settings: "Off", "Weekly, last on 3 Dec 2026", or what went wrong. */
  @NonNull
  static String summary(@NonNull Context context, @NonNull AutoBackup.State state) {
    if (!AutoBackup.isSupported()) return context.getString(R.string.auto_backup_not_supported);
    if (!state.enabled) return context.getString(R.string.auto_backup_off);
    if (state.running) return context.getString(R.string.auto_backup_running);
    if (state.problem != null) return context.getString(state.problem.text);
    String frequency = context.getString(state.frequency.label);
    return state.lastSuccess == 0
        ? context.getString(R.string.auto_backup_summary_none, frequency)
        : context.getString(R.string.auto_backup_summary_last, frequency, date(state.lastSuccess));
  }

  @NonNull
  private String dateTime(long millis) {
    return date(millis) + ", " + DateFormat.getTimeFormat(requireContext()).format(new Date(millis));
  }

  @NonNull
  private static String date(long millis) {
    Calendar c = Calendar.getInstance();
    c.setTimeInMillis(millis);
    return DateLabels.shortDate(c.get(Calendar.YEAR), c.get(Calendar.MONTH),
        c.get(Calendar.DAY_OF_MONTH), Locale.getDefault());
  }

  @NonNull
  private <T extends Preference> T preference(@StringRes int key) {
    return Objects.requireNonNull(this.<T>findPreference(getString(key)));
  }

  private void onClick(@StringRes int key, @NonNull Runnable action) {
    preference(key).setOnPreferenceClickListener(p -> {
      action.run();
      return true;
    });
  }
}
