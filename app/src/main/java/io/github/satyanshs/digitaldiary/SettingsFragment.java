package io.github.satyanshs.digitaldiary;

import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

/**
 * Settings screen ({@code res/xml/settings.xml}; nav_graph {@code settingsFragment}, opened
 * from the home toolbar's gear).
 *
 * <ul>
 *   <li><b>Security</b>: Change PIN, Change security question &rarr; {@link PinFlows}.</li>
 *   <li><b>Backup</b>: Export backup, Import backup &rarr; {@link BackupFlows} (they own the
 *       password sheets, file pickers and result messages).</li>
 *   <li><b>Appearance</b>: Theme (System default / Light / Dark) &rarr; {@link ThemePrefs};
 *       Colour theme &rarr; {@link ColourThemeSheet}.</li>
 *   <li><b>Data</b>: Delete all data. Asks for the PIN first
 *       ({@link PinFlows#requirePin}, request key {@link #REQUEST_DELETE_ALL}), then shows a
 *       confirmation with the number of months and entries and an "Export first" button.</li>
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

  private AppViewModel mViewModel;
  /** Current number of months and entries, for the "Delete all data" confirmation. */
  private int mMonthCount, mEntryCount;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mViewModel.getFolderSummaries().observe(this, this::countData);
    // The PIN check's result (rotation-safe; the listener is re-registered when recreated).
    requireActivity().getSupportFragmentManager().setFragmentResultListener(REQUEST_DELETE_ALL, this,
        (key, result) -> {
          if (result.getBoolean(PinFlows.RESULT_OK)) confirmDeleteAll();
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

  private void onClick(int keyRes, @NonNull Runnable action) {
    Preference preference = findPreference(getString(keyRes));
    if (preference != null) {
      preference.setOnPreferenceClickListener(p -> {
        action.run();
        return true;
      });
    }
  }

  private void countData(@NonNull List<FolderSummary> summaries) {
    mMonthCount = summaries.size();
    int entries = 0;
    for (FolderSummary summary : summaries) entries += summary.entryCount;
    mEntryCount = entries;
  }

  /** "Delete all data": nothing to do if empty, otherwise ask for the PIN first. */
  private void startDeleteAll() {
    if (mMonthCount == 0 && mEntryCount == 0) {
      showSnackbar(getString(R.string.delete_all_empty));
      return;
    }
    PinFlows.requirePin(requireActivity(), REQUEST_DELETE_ALL, getString(R.string.delete_all_pin_reason));
  }

  /** After the PIN check: final confirmation with the amounts, or "Export first". */
  private void confirmDeleteAll() {
    String months = getResources().getQuantityString(R.plurals.month_count, mMonthCount, mMonthCount);
    String entries = getResources().getQuantityString(R.plurals.entry_count, mEntryCount, mEntryCount);
    Dialogs.show(Dialogs.destructive(requireContext())
        .setTitle(R.string.delete_all_title)
        .setMessage(getString(R.string.delete_all_message, months, entries))
        .setNeutralButton(R.string.action_export_first, (dialog, which) ->
            BackupFlows.startExport(requireActivity()))
        .setNegativeButton(R.string.action_cancel, null)
        .setPositiveButton(R.string.action_delete, (dialog, which) -> {
          mViewModel.deleteAll();
          showSnackbar(getString(R.string.all_data_deleted));
        }));
  }

  private void showSnackbar(@NonNull String message) {
    View view = getView();
    if (view != null) NavHelper.snackbar(this, view, message, Snackbar.LENGTH_SHORT).show();
  }
}
