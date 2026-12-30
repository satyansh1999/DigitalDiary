package io.github.satyanshs.digitaldiary;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.Calendar;
import java.util.List;

/**
 * Settings screen ({@code res/xml/settings.xml}; nav_graph {@code settingsFragment}, opened
 * from the home toolbar's gear).
 *
 * <ul>
 *   <li><b>Security</b>: Change PIN, Change security question &rarr; {@link PinFlows}; Lock now
 *       &rarr; {@link MainActivity#lockNow}; Private keyboard (switch,
 *       {@link PrivacyPrefs#KEY_KEYBOARD_LEARNING_OFF}, applied by the entry editor).</li>
 *   <li><b>Privacy</b>: App icon (disguised launcher icon and name) &rarr; a rotation-safe
 *       {@link ConfirmDialogFragment}, then {@link LauncherAliases#apply}.</li>
 *   <li><b>Reminders</b>: Daily writing reminder (switch, {@link WritingReminder#KEY_ENABLED};
 *       on Android 13+ turning it on first asks for the notification permission), Reminder time
 *       (a {@link MaterialTimePicker}) and Skip days I wrote. Each change re-arms or cancels the
 *       alarm ({@link WritingReminder#reschedule}).</li>
 *   <li><b>Backup</b>: Export backup (its summary also says when the last verified export was,
 *       {@link PrivacyPrefs#getLastBackupAt}), Import backup &rarr; {@link BackupFlows} (they own
 *       the password sheets, file pickers and result messages); Backup reminder (Off / 7 / 14 /
 *       30 / 90 days, {@link PrivacyPrefs#KEY_BACKUP_REMINDER_DAYS}; shown by
 *       {@link MainActivity}, but not while the automatic backup is on).</li>
 *   <li><b>Data</b>: Automatic backup &rarr; {@link AutoBackupFragment}; Trash &rarr;
 *       {@link TrashFragment}; Delete all data. That asks for the PIN first
 *       ({@link PinFlows#requirePin}, request key {@link #REQUEST_DELETE_ALL}), then shows a
 *       confirmation with what there is and an "Export first" button
 *       ({@link DeleteAllDialogFragment}, survives rotation).</li>
 *   <li><b>Appearance</b>: Theme (System default / Light / Dark) &rarr; {@link ThemePrefs};
 *       Colour theme &rarr; {@link ColourThemeSheet}.</li>
 *   <li><b>About</b>: app name and version.</li>
 * </ul>
 */
public class SettingsFragment extends PreferenceFragmentCompat {
  /** Fragment-result request key of the PIN check before "Delete all data". */
  static final String REQUEST_DELETE_ALL = "deleteAll";
  /** Fragment tag of the Theme choice dialog. */
  private static final String LIST_DIALOG_TAG = "listPreferenceDialog";
  /** Fragment tag of the colour theme sheet. */
  private static final String COLOUR_THEME_TAG = "colourThemeSheet";
  /** Request key / tag of the "Change app icon?" confirmation; payload {@link #ARG_ALIAS}. */
  private static final String REQUEST_APP_ICON = "appIconConfirm";
  private static final String ARG_ALIAS = "alias";
  private static final String DELETE_ALL_TAG = "deleteAllDialog";
  /** Fragment tag of the reminder's time picker. */
  private static final String REMINDER_TIME_TAG = "reminderTimePicker";

  /** Updates the Export summary when an export finishes while Settings is showing. */
  private final SharedPreferences.OnSharedPreferenceChangeListener mPrefsListener = (prefs, key) -> {
    if (PrivacyPrefs.KEY_LAST_BACKUP_AT.equals(key)) updateExportSummary();
  };

  /** Android 13+ notification permission, asked when the writing reminder is switched on. */
  private ActivityResultLauncher<String> mNotificationPermissionLauncher;
  /** The system's notification settings for this app (the PIN is not asked on return). */
  private ActivityResultLauncher<Intent> mNotificationSettingsLauncher;
  /**
   * The user tried to switch the reminder on while notifications were blocked: switch it on
   * when they come back from the notification settings with notifications allowed.
   */
  private boolean mEnableReminderWhenAllowed;

  private AppViewModel mViewModel;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    // The PIN check's result (rotation-safe; the listener is re-registered when recreated).
    requireActivity().getSupportFragmentManager().setFragmentResultListener(REQUEST_DELETE_ALL, this,
        (key, result) -> {
          if (result.getBoolean(PinFlows.RESULT_OK)) confirmDeleteAll();
        });
    getChildFragmentManager().setFragmentResultListener(DeleteAllDialogFragment.REQUEST_KEY, this,
        (key, result) -> onDeleteAllChoice(result.getInt(DeleteAllDialogFragment.RESULT_CHOICE)));
    mNotificationPermissionLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
          AppLock.cancelSkipNextLock();
          onNotificationPermissionResult(granted);
        });
    mNotificationSettingsLauncher = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> {
          AppLock.cancelSkipNextLock();
          enableReminderIfNowAllowed();
          updateWritingReminderSummary();
        });
    getChildFragmentManager().setFragmentResultListener(REQUEST_APP_ICON, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        changeAppIcon(ConfirmDialogFragment.payload(result).getString(ARG_ALIAS));
      }
    });
  }

  @Override
  public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
    setPreferencesFromResource(R.xml.settings, rootKey);
    FragmentActivity activity = requireActivity();

    onClick(R.string.pref_key_change_pin, () -> PinFlows.showChangePin(activity));
    onClick(R.string.pref_key_security_question, () -> PinFlows.showChangeSecurityQuestion(activity));
    onClick(R.string.pref_key_export, () -> BackupFlows.startExport(activity));
    onClick(R.string.pref_key_save_as_text, () -> TextExport.start(this, SearchFilter.NONE, null));
    onClick(R.string.pref_key_import, () -> BackupFlows.startImport(activity));
    onClick(R.string.pref_key_auto_backup, () ->
        NavHelper.navigate(this, SettingsFragmentDirections.openAutoBackupAction()));
    onClick(R.string.pref_key_trash, () ->
        NavHelper.navigate(this, SettingsFragmentDirections.openTrashAction()));
    onClick(R.string.pref_key_delete_all, this::startDeleteAll);
    onClick(R.string.pref_key_lock_now, () -> MainActivity.lockNow(activity));
    setUpAppIcon(activity);
    setUpWritingReminder();
    updateExportSummary();

    ListPreference theme = findPreference(getString(R.string.pref_key_theme));
    if (theme != null) {
      theme.setOnPreferenceChangeListener((preference, newValue) -> {
        ThemePrefs.apply((String) newValue);
        return true;
      });
    }

    Preference colourTheme = findPreference(getString(R.string.pref_key_colour_theme));
    if (colourTheme != null) {
      colourTheme.setSummary(ThemePrefs.savedColourTheme(activity).label);
      colourTheme.setOnPreferenceClickListener(p -> {
        if (getChildFragmentManager().findFragmentByTag(COLOUR_THEME_TAG) == null) {
          new ColourThemeSheet().show(getChildFragmentManager(), COLOUR_THEME_TAG);
        }
        return true;
      });
    }

    Preference version = findPreference(getString(R.string.pref_key_version));
    if (version != null) version.setSummary(getString(R.string.pref_version, BuildConfig.VERSION_NAME));
  }

  /**
   * Colours "Delete all data" (title and icon) as a destructive action once the theme is known.
   * The XML gives it no title, because Preference#setTitle ignores a title whose text is
   * unchanged, even if only its colour spans differ.
   */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    Preference deleteAll = findPreference(getString(R.string.pref_key_delete_all));
    if (deleteAll != null) {
      int error = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorError);
      SpannableString title = new SpannableString(getString(R.string.pref_delete_all));
      title.setSpan(new ForegroundColorSpan(error), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      deleteAll.setTitle(title);
      Drawable icon = deleteAll.getIcon();
      if (icon != null) {
        icon = DrawableCompat.wrap(icon).mutate();
        DrawableCompat.setTint(icon, error);
        deleteAll.setIcon(icon);
      }
    }
    Preference autoBackup = findPreference(getString(R.string.pref_key_auto_backup));
    AutoBackup.getInstance().getState().observe(getViewLifecycleOwner(), state -> {
      if (autoBackup != null) {
        autoBackup.setSummary(AutoBackupFragment.summary(requireContext(), state));
        autoBackup.setEnabled(AutoBackup.isSupported());
      }
      setUpBackupReminder(requireContext());
    });
    Preference trash = findPreference(getString(R.string.pref_key_trash));
    mViewModel.getTrash().observe(getViewLifecycleOwner(), entries -> {
      if (trash == null) return;
      trash.setSummary(entries.isEmpty() ? getString(R.string.trash_summary_empty)
          : getResources().getQuantityString(R.plurals.trash_summary, entries.size(), entries.size()));
    });
    // A time picker restored after rotation has lost its listener: attach it again.
    Fragment picker = getChildFragmentManager().findFragmentByTag(REMINDER_TIME_TAG);
    if (picker instanceof MaterialTimePicker) attachTimePicker((MaterialTimePicker) picker);
  }

  /**
   * Shows the ListPreference (Theme) dialog as {@link SecureListPreferenceDialog} (Material 3
   * look, secure window); other preference dialogs use the default.
   */
  @Override
  public void onDisplayPreferenceDialog(@NonNull Preference preference) {
    if (preference instanceof ListPreference) {
      if (getChildFragmentManager().findFragmentByTag(LIST_DIALOG_TAG) != null) return;
      SecureListPreferenceDialog.create(preference.getKey())
          .show(getChildFragmentManager(), LIST_DIALOG_TAG);
    } else {
      super.onDisplayPreferenceDialog(preference);
    }
  }

  @Override
  public void onResume() {
    super.onResume();
    // "Last backup: N days ago" moves on with the date; an export may also have just finished.
    updateExportSummary();
    // Notifications may have been allowed or blocked in system settings meanwhile.
    updateWritingReminderSummary();
    PreferenceManager.getDefaultSharedPreferences(requireContext())
        .registerOnSharedPreferenceChangeListener(mPrefsListener);
  }

  @Override
  public void onPause() {
    PreferenceManager.getDefaultSharedPreferences(requireContext())
        .unregisterOnSharedPreferenceChangeListener(mPrefsListener);
    super.onPause();
  }

  // --- Reminders: daily writing reminder ------------------------------------------------------

  private void setUpWritingReminder() {
    SwitchPreferenceCompat reminder = findPreference(getString(R.string.pref_key_writing_reminder));
    if (reminder != null) {
      reminder.setOnPreferenceChangeListener((p, newValue) -> {
        boolean on = Boolean.TRUE.equals(newValue);
        if (on && needsNotificationPermission()) {
          // Turned on once the permission is granted (onNotificationPermissionResult).
          if (!AppLock.launchExternal(() -> mNotificationPermissionLauncher.launch(
              Manifest.permission.POST_NOTIFICATIONS))) {
            showNotificationsOff();
          }
          return false;
        }
        applyWritingReminder(on);
        return true;
      });
    }
    Preference time = findPreference(getString(R.string.pref_key_writing_reminder_time));
    if (time != null) time.setOnPreferenceClickListener(p -> {
      showTimePicker();
      return true;
    });
    updateWritingReminderSummary();
  }

  private boolean needsNotificationPermission() {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED;
  }

  private void onNotificationPermissionResult(boolean granted) {
    if (!isAdded()) return;
    if (granted) {
      SwitchPreferenceCompat reminder = findPreference(getString(R.string.pref_key_writing_reminder));
      if (reminder != null) reminder.setChecked(true);
      applyWritingReminder(true);
    } else {
      showNotificationsOff();
    }
  }

  /** Arms or cancels the alarm for the new switch state (the preference stores the value). */
  private void applyWritingReminder(boolean on) {
    Context context = requireContext();
    if (on) {
      WritingReminder.schedule(context, WritingReminder.getMinuteOfDay(context));
      if (!WritingReminder.canNotify(context)) showNotificationsOff();
    } else {
      WritingReminder.cancel(context);
    }
    // The preference stores the new value after this listener returns.
    View view = getView();
    if (view != null) view.post(this::updateWritingReminderSummary);
  }

  private void enableReminderIfNowAllowed() {
    if (!mEnableReminderWhenAllowed || !isAdded()) return;
    mEnableReminderWhenAllowed = false;
    SwitchPreferenceCompat reminder = findPreference(getString(R.string.pref_key_writing_reminder));
    if (reminder != null && !reminder.isChecked() && !needsNotificationPermission()
        && WritingReminder.canNotify(requireContext())) {
      reminder.setChecked(true);
      applyWritingReminder(true);
    }
  }

  private void showNotificationsOff() {
    View view = getView();
    if (view == null) return;
    SwitchPreferenceCompat reminder = findPreference(getString(R.string.pref_key_writing_reminder));
    mEnableReminderWhenAllowed = reminder != null && !reminder.isChecked();
    NavHelper.snackbar(this, view, getString(R.string.writing_reminder_permission_denied),
            Snackbar.LENGTH_LONG)
        .setAction(R.string.writing_reminder_action_settings, v -> openNotificationSettings())
        .show();
  }

  /** This app's notification settings (Android 8+) or its app details page. */
  private void openNotificationSettings() {
    Context context = requireContext();
    Intent intent;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
          .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
    } else {
      intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
          Uri.fromParts("package", context.getPackageName(), null));
    }
    AppLock.launchExternal(() -> mNotificationSettingsLauncher.launch(intent));
  }

  private void showTimePicker() {
    FragmentManager fm = getChildFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(REMINDER_TIME_TAG) != null) return;
    int minutes = WritingReminder.getMinuteOfDay(requireContext());
    MaterialTimePicker picker = new MaterialTimePicker.Builder()
        .setTimeFormat(DateFormat.is24HourFormat(requireContext())
            ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
        .setHour(minutes / 60)
        .setMinute(minutes % 60)
        .setTitleText(R.string.writing_reminder_time_picker_title)
        .build();
    attachTimePicker(picker);
    picker.show(fm, REMINDER_TIME_TAG);
  }

  /** Listens for OK on {@code picker} and gives its window FLAG_SECURE, like every dialog. */
  private void attachTimePicker(@NonNull MaterialTimePicker picker) {
    picker.addOnPositiveButtonClickListener(v -> {
      Context context = requireContext();
      WritingReminder.setMinuteOfDay(context, picker.getHour() * 60 + picker.getMinute());
      WritingReminder.reschedule(context);
      updateWritingReminderSummary();
    });
    picker.getLifecycle().addObserver(new DefaultLifecycleObserver() {
      @Override
      public void onStart(@NonNull LifecycleOwner owner) {
        SecureWindows.apply(picker.getDialog());
      }
    });
  }

  /** "Every day at 9:00 PM", or why it can't notify, plus the disguise caveat. */
  private void updateWritingReminderSummary() {
    if (!isAdded()) return;
    Context context = requireContext();
    String time = formatMinuteOfDay(context, WritingReminder.getMinuteOfDay(context));
    Preference timePref = findPreference(getString(R.string.pref_key_writing_reminder_time));
    if (timePref != null) timePref.setSummary(time);
    SwitchPreferenceCompat reminder = findPreference(getString(R.string.pref_key_writing_reminder));
    if (reminder == null) return;
    String summary;
    if (!reminder.isChecked()) {
      summary = getString(R.string.pref_writing_reminder_off);
    } else if (!WritingReminder.canNotify(context)) {
      summary = getString(R.string.pref_writing_reminder_blocked);
    } else {
      summary = getString(R.string.pref_writing_reminder_on, time);
    }
    if (reminder.isChecked()
        && !PrivacyPrefs.ALIAS_DEFAULT.equals(PrivacyPrefs.get(context).getLauncherAlias())) {
      summary = getString(R.string.pref_writing_reminder_disguised, summary);
    }
    reminder.setSummary(summary);
  }

  /** Formats minutes after midnight in the device's 12- or 24-hour style. */
  @NonNull
  private static String formatMinuteOfDay(@NonNull Context context, int minuteOfDay) {
    Calendar c = Calendar.getInstance();
    c.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
    c.set(Calendar.MINUTE, minuteOfDay % 60);
    return DateFormat.getTimeFormat(context).format(c.getTime());
  }

  // --- Privacy: App icon ---------------------------------------------------------------------------

  /** Fills the App icon list from {@link LauncherAliases.Option} and selects the enabled alias. */
  private void setUpAppIcon(@NonNull Context context) {
    ListPreference appIcon = findPreference(getString(R.string.pref_key_launcher_alias));
    if (appIcon == null) return;
    LauncherAliases.Option[] options = LauncherAliases.Option.values();
    CharSequence[] entries = new CharSequence[options.length];
    CharSequence[] values = new CharSequence[options.length];
    for (LauncherAliases.Option option : options) {
      entries[option.ordinal()] = option == LauncherAliases.Option.DEFAULT
          ? getString(R.string.app_icon_option_default)
          : getString(option.label);
      values[option.ordinal()] = option.key;
    }
    appIcon.setEntries(entries);
    appIcon.setEntryValues(values);
    // The component state is the truth (persistent="false": setValue does not write the pref).
    appIcon.setValue(LauncherAliases.current(context).key);
    appIcon.setSummaryProvider(p -> getString(R.string.pref_app_icon_summary,
        getString(LauncherAliases.fromKey(((ListPreference) p).getValue()).label)));
    appIcon.setOnPreferenceChangeListener((preference, newValue) -> {
      LauncherAliases.Option chosen = LauncherAliases.fromKey((String) newValue);
      if (chosen.key.equals(appIcon.getValue())) return false;
      Bundle payload = new Bundle(1);
      payload.putString(ARG_ALIAS, chosen.key);
      ConfirmDialogFragment.builder(REQUEST_APP_ICON)
          .title(R.string.app_icon_confirm_title)
          .message(getString(R.string.app_icon_confirm_message, getString(chosen.label)))
          .positiveButton(R.string.app_icon_confirm_action)
          .payload(payload)
          .show(getChildFragmentManager(), REQUEST_APP_ICON);
      // Applied only after the confirmation (changeAppIcon).
      return false;
    });
  }

  /** After "Change": switches the launcher alias and updates the list and Recents label. */
  private void changeAppIcon(@Nullable String key) {
    FragmentActivity activity = getActivity();
    if (activity == null || key == null) return;
    LauncherAliases.Option chosen = LauncherAliases.fromKey(key);
    try {
      LauncherAliases.apply(activity, chosen);
    } catch (RuntimeException e) {
      // E.g. SecurityException / IllegalArgumentException from PackageManager.
      showSnackbar(getString(R.string.app_icon_failed));
      return;
    }
    ListPreference appIcon = findPreference(getString(R.string.pref_key_launcher_alias));
    if (appIcon != null) appIcon.setValue(chosen.key);
    LauncherAliases.applyTaskDescription(activity);
    // Android removes the task that was started from the alias just disabled, so this screen
    // usually closes now (the app then counts as backgrounded and AppLock locks it): confirm
    // with a toast, which outlives the task.
    Toast.makeText(activity.getApplicationContext(),
        getString(R.string.app_icon_changed, getString(chosen.label)), Toast.LENGTH_LONG).show();
  }

  // --- Backup: last backup and reminder ----------------------------------------------------------

  /** Export summary: the usual text plus "Last backup: never / today / N days ago". */
  private void updateExportSummary() {
    Preference export = findPreference(getString(R.string.pref_key_export));
    Context context = getContext();
    if (export == null || context == null) return;
    long days = PrivacyPrefs.get(context).daysSinceLastBackup(System.currentTimeMillis());
    String last;
    if (days < 0) {
      last = getString(R.string.backup_last_never);
    } else if (days == 0) {
      last = getString(R.string.backup_last_today);
    } else if (days == 1) {
      last = getString(R.string.backup_last_yesterday);
    } else {
      int n = (int) Math.min(days, Integer.MAX_VALUE);
      last = getResources().getQuantityString(R.plurals.backup_last_days, n, n);
    }
    export.setSummary(getString(R.string.pref_export_summary) + "\n" + last);
  }

  /**
   * Backup reminder list: Off / Every 7, 14, 30, 90 days. Called again when the automatic backup
   * is turned on or off, which changes the summary.
   */
  private void setUpBackupReminder(@NonNull Context context) {
    ListPreference reminder = findPreference(getString(R.string.pref_key_backup_reminder_days));
    if (reminder == null) return;
    int[] choices = PrivacyPrefs.REMINDER_DAY_CHOICES;
    CharSequence[] entries = new CharSequence[choices.length];
    CharSequence[] values = new CharSequence[choices.length];
    for (int i = 0; i < choices.length; i++) {
      int days = choices[i];
      entries[i] = days == 0
          ? getString(R.string.backup_reminder_off)
          : getResources().getQuantityString(R.plurals.backup_reminder_every_days, days, days);
      values[i] = String.valueOf(days);
    }
    reminder.setEntries(entries);
    reminder.setEntryValues(values);
    // A stored value that is not one of the choices (none today) would show no selection.
    if (reminder.findIndexOfValue(reminder.getValue()) < 0) {
      reminder.setValue(String.valueOf(PrivacyPrefs.get(context).getBackupReminderDays()));
    }
    reminder.setSummaryProvider(p -> {
      if (AutoBackup.getInstance().isEnabled()) {
        return getString(R.string.pref_backup_reminder_not_needed);
      }
      int days = PrivacyPrefs.get(requireContext()).getBackupReminderDays();
      String value = ((ListPreference) p).getValue();
      if (value != null) {
        try {
          days = Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
          // Keep the stored value.
        }
      }
      if (days <= 0) return getString(R.string.pref_backup_reminder_summary_off);
      return getString(R.string.pref_backup_reminder_summary,
          getResources().getQuantityString(R.plurals.backup_reminder_days_span, days, days));
    });
  }

  private void onClick(int keyRes, @NonNull Runnable action) {
    Preference preference = findPreference(getString(keyRes));
    if (preference != null) {
      preference.setOnPreferenceClickListener(p -> {
        action.run();
        return true;
      });
    }
  }

  // --- Data: delete all --------------------------------------------------------------------------

  /** Receives what "Delete all data" would delete. */
  private interface CountsConsumer {
    void accept(@NonNull DeleteAllDialogFragment.Counts counts);
  }

  /** A step of {@link #countThen}: an error ends the counting with a message. */
  private abstract class Count<T> implements DiaryRepository.ResultCallback<T> {
    @Override
    public void onError(Exception e) {
      if (isAdded()) showSnackbar(getString(R.string.delete_all_count_failed));
    }
  }

  /**
   * Counts everything straight from the database (entries whose month is missing are included),
   * then hands it to {@code then} if this screen is still attached.
   */
  private void countThen(@NonNull CountsConsumer then) {
    DeleteAllDialogFragment.Counts counts = new DeleteAllDialogFragment.Counts();
    mViewModel.countFolders(new Count<Integer>() {
      @Override
      public void onSuccess(Integer months) {
        counts.months = months;
        mViewModel.countEntries(new Count<Integer>() {
          @Override
          public void onSuccess(Integer entries) {
            counts.entries = entries;
            mViewModel.countTrash(new Count<Integer>() {
              @Override
              public void onSuccess(Integer trash) {
                counts.trash = trash;
                mViewModel.getOpenDrafts(new Count<List<EntryDraft>>() {
                  @Override
                  public void onSuccess(List<EntryDraft> drafts) {
                    counts.drafts = drafts.size();
                    if (isAdded()) then.accept(counts);
                  }
                });
              }
            });
          }
        });
      }
    });
  }

  /** "Delete all data": nothing to do if empty, otherwise ask for the PIN first. */
  private void startDeleteAll() {
    countThen(counts -> {
      if (counts.isEmpty()) {
        showSnackbar(getString(R.string.delete_all_empty));
      } else {
        PinFlows.requirePin(requireActivity(), REQUEST_DELETE_ALL,
            getString(R.string.delete_all_pin_reason));
      }
    });
  }

  /** After the PIN check: count again, then the final confirmation or "Export first". */
  private void confirmDeleteAll() {
    countThen(counts -> {
      FragmentManager fm = getChildFragmentManager();
      if (fm.isStateSaved() || fm.findFragmentByTag(DELETE_ALL_TAG) != null) return;
      boolean backupsStay = AutoBackup.getInstance().current().fileCount > 0;
      DeleteAllDialogFragment.newInstance(counts, backupsStay).show(fm, DELETE_ALL_TAG);
    });
  }

  private void onDeleteAllChoice(int choice) {
    if (choice == DeleteAllDialogFragment.CHOICE_EXPORT) {
      BackupFlows.startExport(requireActivity());
    } else if (choice == DeleteAllDialogFragment.CHOICE_DELETE) {
      new HomePrefs(requireContext()).clear();
      new StatsPrefs(requireContext()).clearHiddenWords();
      Context app = requireContext().getApplicationContext();
      mViewModel.deleteAll(new DiaryRepository.ResultCallback<Void>() {
        @Override
        public void onSuccess(Void result) {
          showSnackbar(app.getString(R.string.all_data_deleted));
        }

        @Override
        public void onError(Exception e) {
          // A toast, because the user must learn of it even after leaving this screen.
          Toast.makeText(app, R.string.delete_all_failed, Toast.LENGTH_LONG).show();
        }
      });
    }
  }

  private void showSnackbar(@NonNull String message) {
    View view = getView();
    if (view != null) NavHelper.snackbar(this, view, message, Snackbar.LENGTH_SHORT).show();
  }
}
