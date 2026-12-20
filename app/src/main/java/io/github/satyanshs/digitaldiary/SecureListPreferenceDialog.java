package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.preference.ListPreference;
import androidx.preference.PreferenceFragmentCompat;

/**
 * Single-choice dialog for a {@link ListPreference} (Settings &rarr; Theme), built with
 * {@link Dialogs} so it has the Material 3 look of the app's other dialogs, and with its window
 * marked secure ({@link SecureWindows}). Replaces androidx.preference's own list dialog; shown by
 * {@link SettingsFragment#onDisplayPreferenceDialog} in the settings fragment's child fragment
 * manager, so it finds the preference again after a rotation.
 */
public class SecureListPreferenceDialog extends DialogFragment {
  private static final String ARG_KEY = "key";

  /** @param key key of the ListPreference to edit */
  @NonNull
  static SecureListPreferenceDialog create(@NonNull String key) {
    SecureListPreferenceDialog dialog = new SecureListPreferenceDialog();
    Bundle args = new Bundle(1);
    args.putString(ARG_KEY, key);
    dialog.setArguments(args);
    return dialog;
  }

  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    ListPreference preference = findListPreference();
    if (preference == null) {
      // Not hosted by the settings screen (should not happen): an empty dialog, closed in onStart.
      return Dialogs.builder(requireContext()).create();
    }
    CharSequence[] values = preference.getEntryValues();
    return Dialogs.builder(requireContext())
        .setTitle(preference.getTitle())
        .setSingleChoiceItems(preference.getEntries(),
            preference.findIndexOfValue(preference.getValue()), (dialog, which) -> {
              String value = values[which].toString();
              // Same contract as the androidx dialog: the change listener may veto the value.
              if (preference.callChangeListener(value)) preference.setValue(value);
              dismiss();
            })
        .setNegativeButton(R.string.action_cancel, null)
        .create();
  }

  @Override
  public void onStart() {
    super.onStart();
    SecureWindows.apply(getDialog());
    if (findListPreference() == null) dismiss();
  }

  @Nullable
  private ListPreference findListPreference() {
    Fragment parent = getParentFragment();
    String key = requireArguments().getString(ARG_KEY);
    if (parent instanceof PreferenceFragmentCompat && key != null) {
      return ((PreferenceFragmentCompat) parent).findPreference(key);
    }
    return null;
  }
}
