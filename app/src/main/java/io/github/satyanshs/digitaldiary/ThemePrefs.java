package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

/**
 * The "Theme" setting (System default / Light / Dark).
 *
 * <p>The value is stored by the ListPreference in {@code res/xml/settings.xml} under
 * {@link #KEY_THEME} in the default SharedPreferences. {@link DiaryApplication} calls
 * {@link #applySaved(Context)} at process start, and {@link SettingsFragment} calls
 * {@link #apply(String)} when the user changes it (AppCompat then recreates the activities).
 */
public final class ThemePrefs {

  /** Preference key; must match {@code @string/pref_key_theme}. */
  public static final String KEY_THEME = "theme";
  /** Stored values; must match {@code @array/theme_values}. */
  public static final String SYSTEM = "system", LIGHT = "light", DARK = "dark";

  private ThemePrefs() {}

  /** Applies the saved theme (System default if none was saved yet). */
  public static void applySaved(@NonNull Context context) {
    apply(PreferenceManager.getDefaultSharedPreferences(context).getString(KEY_THEME, SYSTEM));
  }

  /** Applies {@code value} ({@link #SYSTEM}, {@link #LIGHT} or {@link #DARK}) app-wide. */
  public static void apply(@Nullable String value) {
    AppCompatDelegate.setDefaultNightMode(nightModeFor(value, Build.VERSION.SDK_INT));
  }

  /**
   * Maps a stored value to an {@link AppCompatDelegate} night mode. "System default" follows the
   * system dark theme on Android 10+ (API 29), and Battery Saver on older versions, which have no
   * system-wide dark theme. Unknown values count as "System default".
   */
  static int nightModeFor(@Nullable String value, int sdkInt) {
    if (LIGHT.equals(value)) return AppCompatDelegate.MODE_NIGHT_NO;
    if (DARK.equals(value)) return AppCompatDelegate.MODE_NIGHT_YES;
    return sdkInt >= Build.VERSION_CODES.Q
        ? AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        : AppCompatDelegate.MODE_NIGHT_AUTO_BATTERY;
  }
}
