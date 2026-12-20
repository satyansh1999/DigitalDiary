package io.github.satyanshs.digitaldiary;

import android.app.Activity;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.preference.PreferenceManager;

import com.google.android.material.color.DynamicColors;

/**
 * The two appearance settings, both stored in the default SharedPreferences:
 *
 * <ul>
 *   <li><b>Theme</b> (System default / Light / Dark), stored by the ListPreference in
 *       {@code res/xml/settings.xml} under {@link #KEY_THEME}. {@link DiaryApplication} calls
 *       {@link #applySaved(Context)} at process start, and {@link SettingsFragment} calls
 *       {@link #apply(String)} when the user changes it (AppCompat then recreates the
 *       activities).</li>
 *   <li><b>Colour theme</b> ({@link ColourTheme}), stored under {@link #KEY_COLOUR_THEME} by
 *       {@link ColourThemeSheet}. Each themed Activity calls {@link #applyColourTheme(Activity)}
 *       at the start of {@code onCreate}; the sheet recreates the Activity after a change.
 *       {@link LockScreenActivity} does not: the stealth lock screen stays black.</li>
 * </ul>
 */
public final class ThemePrefs {

  /** Preference key; must match {@code @string/pref_key_theme}. */
  public static final String KEY_THEME = "theme";
  /** Stored values; must match {@code @array/theme_values}. */
  public static final String SYSTEM = "system", LIGHT = "light", DARK = "dark";
  /** Preference key of the colour theme ({@link ColourTheme#value}). */
  public static final String KEY_COLOUR_THEME = "colour_theme";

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

  /** @return the saved colour theme ({@link ColourTheme#DEFAULT} if none or unknown). */
  @NonNull
  public static ColourTheme savedColourTheme(@NonNull Context context) {
    return ColourTheme.fromValue(PreferenceManager.getDefaultSharedPreferences(context)
        .getString(KEY_COLOUR_THEME, null), Build.VERSION.SDK_INT);
  }

  /** Saves {@code theme}; it takes effect when an Activity is (re)created. */
  public static void saveColourTheme(@NonNull Context context, @NonNull ColourTheme theme) {
    PreferenceManager.getDefaultSharedPreferences(context).edit()
        .putString(KEY_COLOUR_THEME, theme.value).apply();
  }

  /**
   * Applies the saved colour theme to {@code activity}'s theme. Call at the start of
   * {@code onCreate}, before {@code super.onCreate} (so restored dialogs and sheets get it too)
   * and before {@code setContentView}.
   */
  public static void applyColourTheme(@NonNull Activity activity) {
    ColourTheme theme = savedColourTheme(activity);
    if (theme == ColourTheme.WALLPAPER) {
      DynamicColors.applyToActivityIfAvailable(activity);
    } else if (theme.overlay != 0) {
      activity.getTheme().applyStyle(theme.overlay, true);
    }
  }

  /**
   * @return a context themed with {@code theme} on top of Theme.DigitalDiary, in the light/dark
   *     mode of {@code context}; used for the picker's colour previews.
   */
  @NonNull
  static Context previewContext(@NonNull Context context, @NonNull ColourTheme theme) {
    // The base theme is re-applied over the caller's (already overlaid) theme, so every preview
    // starts from the default colours.
    ContextThemeWrapper base = new ContextThemeWrapper(context, R.style.Theme_DigitalDiary);
    if (theme == ColourTheme.WALLPAPER) return DynamicColors.wrapContextIfAvailable(base);
    if (theme.overlay != 0) base.getTheme().applyStyle(theme.overlay, true);
    return base;
  }
}
