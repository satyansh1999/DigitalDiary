package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;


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
 *   <li><b>Backup</b>: Export backup (its summary also says when the last verified export was,
 *       {@link PrivacyPrefs#getLastBackupAt}), Import backup &rarr; {@link BackupFlows} (they own
 *       the password sheets, file pickers and result messages); Backup reminder (Off / 7 / 14 /
 *       30 / 90 days, {@link PrivacyPrefs#KEY_BACKUP_REMINDER_DAYS}; shown by
 *       {@link MainActivity}).</li>
 *   <li><b>Appearance</b>: Theme (System default / Light / Dark) &rarr; {@link ThemePrefs};
 *       Colour theme &rarr; {@link ColourThemeSheet}.</li>
 *   <li><b>Data</b>: Delete all data. Asks for the PIN first
 *       ({@link PinFlows#requirePin}, request key {@link #REQUEST_DELETE_ALL}), then shows a
 *       confirmation with the number of months and entries and an "Export first" button
 *       ({@link DeleteAllDialogFragment}, survives rotation).</li>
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

  /** Updates the Export summary when an export finishes while Settings is showing. */
  private final SharedPreferences.OnSharedPreferenceChangeListener mPrefsListener = (prefs, key) -> {
    if (PrivacyPrefs.KEY_LAST_BACKUP_AT.equals(key)) updateExportSummary();
  };

  private AppViewModel mViewModel;
  /** Current number of months and entries, for the "Delete all data" confirmation. */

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
    onClick(R.string.pref_key_import, () -> BackupFlows.startImport(activity));
    onClick(R.string.pref_key_delete_all, this::startDeleteAll);
    onClick(R.string.pref_key_lock_now, () -> MainActivity.lockNow(activity));
    setUpAppIcon(activity);
    setUpBackupReminder(activity);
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
    PreferenceManager.getDefaultSharedPreferences(requireContext())
        .registerOnSharedPreferenceChangeListener(mPrefsListener);
  }

  @Override
  public void onPause() {
    PreferenceManager.getDefaultSharedPreferences(requireContext())
        .unregisterOnSharedPreferenceChangeListener(mPrefsListener);
    super.onPause();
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

  /** Backup reminder list: Off / Every 7, 14, 30, 90 days. */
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

  /** Receives the month and entry counts for "Delete all data". */
  private interface CountsConsumer {
    void accept(int months, int entries);
  }

  /**
   * Counts months and entries straight from the database (B6: entries whose month is missing
   * are included), then hands both to {@code then} if this screen is still attached.
   */
  private void countThen(@NonNull CountsConsumer then) {
    mViewModel.countFolders(new DiaryRepository.ResultCallback<Integer>() {
      @Override
      public void onSuccess(Integer months) {
        mViewModel.countEntries(new DiaryRepository.ResultCallback<Integer>() {
          @Override
          public void onSuccess(Integer entries) {
            if (isAdded()) then.accept(months, entries);
          }

          @Override
          public void onError(Exception e) {
            onCountFailed();
          }
        });
      }

      @Override
      public void onError(Exception e) {
        onCountFailed();
      }
    });
  }

  private void onCountFailed() {
    if (isAdded()) showSnackbar(getString(R.string.delete_all_count_failed));
  }

  /** "Delete all data": nothing to do if empty, otherwise ask for the PIN first. */
  private void startDeleteAll() {
    countThen((months, entries) -> {
      if (months == 0 && entries == 0) {
        showSnackbar(getString(R.string.delete_all_empty));
      } else {
        PinFlows.requirePin(requireActivity(), REQUEST_DELETE_ALL,
            getString(R.string.delete_all_pin_reason));
      }
    });
  }

  /** After the PIN check: count again, then the final confirmation or "Export first". */
  private void confirmDeleteAll() {
    countThen((months, entries) -> {
      FragmentManager fm = getChildFragmentManager();
      if (fm.isStateSaved() || fm.findFragmentByTag(DELETE_ALL_TAG) != null) return;
      DeleteAllDialogFragment.newInstance(months, entries).show(fm, DELETE_ALL_TAG);
    });
  }

  private void onDeleteAllChoice(int choice) {
    if (choice == DeleteAllDialogFragment.CHOICE_EXPORT) {
      BackupFlows.startExport(requireActivity());
    } else if (choice == DeleteAllDialogFragment.CHOICE_DELETE) {
      mViewModel.deleteAll();
      showSnackbar(getString(R.string.all_data_deleted));
    }
  }

  private void showSnackbar(@NonNull String message) {
    View view = getView();
    if (view != null) NavHelper.snackbar(this, view, message, Snackbar.LENGTH_SHORT).show();
  }
}
