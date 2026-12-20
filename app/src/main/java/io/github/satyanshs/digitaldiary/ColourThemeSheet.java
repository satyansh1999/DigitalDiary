package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.fragment.app.FragmentActivity;

/**
 * Bottom sheet for Settings &rarr; Colour theme ({@code sheet_colour_theme.xml}). Lists the
 * {@link ColourTheme}s available on this Android version, each with a {@link ThemeSwatchView}
 * preview in the current light/dark mode. Tapping another theme saves it
 * ({@link ThemePrefs#saveColourTheme}) and recreates the Activity so it applies at once.
 *
 * <p>Shown by {@link SettingsFragment} in its child fragment manager. Extends
 * {@link SecureBottomSheet} for the secure window and fully expanded, non-draggable sheet.
 */
public class ColourThemeSheet extends SecureBottomSheet {

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_colour_theme, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    view.findViewById(R.id.button_colour_theme_cancel).setOnClickListener(v -> dismiss());

    Context context = requireContext();
    ColourTheme current = ThemePrefs.savedColourTheme(context);
    ViewGroup list = view.findViewById(R.id.list_colour_themes);
    LayoutInflater inflater = LayoutInflater.from(context);
    for (ColourTheme theme : ColourTheme.available(Build.VERSION.SDK_INT)) {
      View row = inflater.inflate(R.layout.item_colour_theme, list, false);
      ThemeSwatchView swatch = row.findViewById(R.id.swatch_colour_theme);
      swatch.setColours(ThemePrefs.previewContext(context, theme));
      ((TextView) row.findViewById(R.id.text_colour_theme_name)).setText(theme.label);
      ((TextView) row.findViewById(R.id.text_colour_theme_summary)).setText(theme.summary);
      boolean selected = theme == current;
      ((RadioButton) row.findViewById(R.id.radio_colour_theme)).setChecked(selected);
      // TalkBack: read the row as one checkable item ("Nord, Cool arctic blues, checked").
      ViewCompat.setAccessibilityDelegate(row, new AccessibilityDelegateCompat() {
        @Override
        public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                                                      @NonNull AccessibilityNodeInfoCompat info) {
          super.onInitializeAccessibilityNodeInfo(host, info);
          info.setClassName(RadioButton.class.getName());
          info.setCheckable(true);
          info.setChecked(selected);
        }
      });
      row.setOnClickListener(v -> choose(theme, current));
      list.addView(row);
    }
  }

  private void choose(@NonNull ColourTheme theme, @NonNull ColourTheme current) {
    FragmentActivity activity = requireActivity();
    dismissAllowingStateLoss();
    if (theme == current) return;
    ThemePrefs.saveColourTheme(activity, theme);
    // Recreated after the sheet's removal has been committed, so the sheet is not restored.
    activity.getWindow().getDecorView().post(activity::recreate);
  }
}
