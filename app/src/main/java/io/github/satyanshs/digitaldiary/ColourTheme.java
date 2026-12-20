package io.github.satyanshs.digitaldiary;

import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.StyleRes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The colour themes offered in Settings &rarr; Colour theme. Each works in light and dark mode
 * (the night mode is a separate setting, see {@link ThemePrefs}).
 *
 * <ul>
 *   <li>{@link #INDIGO}, the default, is {@code Theme.DigitalDiary} itself (no overlay).</li>
 *   <li>{@link #WALLPAPER} uses Material's dynamic colour (Android 12+ wallpaper colours); it is
 *       only offered on API 31+ and falls back to the default below that.</li>
 *   <li>The others are colour-role overlays ({@code ThemeOverlay.DigitalDiary.Palette.*} in
 *       {@code values/themes_palettes.xml} and {@code values-night/themes_palettes.xml}) built
 *       from well-known open palettes.</li>
 * </ul>
 *
 * <p>{@link #value} is what is stored in the preferences, so never rename one; the enum order is
 * the order of the picker.
 */
public enum ColourTheme {
  INDIGO("indigo", R.string.colour_theme_indigo,
      R.string.colour_theme_indigo_summary, 0),
  WALLPAPER("wallpaper", R.string.colour_theme_wallpaper,
      R.string.colour_theme_wallpaper_summary, 0),
  NORD("nord", R.string.colour_theme_nord,
      R.string.colour_theme_nord_summary, R.style.ThemeOverlay_DigitalDiary_Palette_Nord),
  SOLARIZED("solarized", R.string.colour_theme_solarized,
      R.string.colour_theme_solarized_summary, R.style.ThemeOverlay_DigitalDiary_Palette_Solarized),
  GRUVBOX("gruvbox", R.string.colour_theme_gruvbox,
      R.string.colour_theme_gruvbox_summary, R.style.ThemeOverlay_DigitalDiary_Palette_Gruvbox),
  CATPPUCCIN("catppuccin", R.string.colour_theme_catppuccin,
      R.string.colour_theme_catppuccin_summary, R.style.ThemeOverlay_DigitalDiary_Palette_Catppuccin),
  ROSE_PINE("rose_pine", R.string.colour_theme_rose_pine,
      R.string.colour_theme_rose_pine_summary, R.style.ThemeOverlay_DigitalDiary_Palette_RosePine),
  DRACULA("dracula", R.string.colour_theme_dracula,
      R.string.colour_theme_dracula_summary, R.style.ThemeOverlay_DigitalDiary_Palette_Dracula);

  /** The default (and the fallback for unknown or unavailable stored values). */
  public static final ColourTheme DEFAULT = INDIGO;

  /** Stored preference value. */
  @NonNull
  public final String value;
  /** Name shown in the picker and the Settings summary. */
  @StringRes
  public final int label;
  /** One-line description shown under the name in the picker. */
  @StringRes
  public final int summary;
  /** Theme overlay applied on top of Theme.DigitalDiary, or 0 for none. */
  @StyleRes
  public final int overlay;

  ColourTheme(@NonNull String value, @StringRes int label, @StringRes int summary,
              @StyleRes int overlay) {
    this.value = value;
    this.label = label;
    this.summary = summary;
    this.overlay = overlay;
  }

  /** @return true if this theme can be used on Android {@code sdkInt}. */
  public boolean isAvailable(int sdkInt) {
    return this != WALLPAPER || sdkInt >= Build.VERSION_CODES.S;
  }

  /**
   * Maps a stored value to a theme. A missing or unknown value, or one not available on this
   * Android version (Wallpaper below Android 12, e.g. after restoring a backup of the
   * preferences on an older phone), gives {@link #DEFAULT}.
   */
  @NonNull
  public static ColourTheme fromValue(@Nullable String value, int sdkInt) {
    for (ColourTheme theme : values()) {
      if (theme.value.equals(value)) return theme.isAvailable(sdkInt) ? theme : DEFAULT;
    }
    return DEFAULT;
  }

  /** @return the themes offered on Android {@code sdkInt}, in picker order. */
  @NonNull
  public static List<ColourTheme> available(int sdkInt) {
    List<ColourTheme> list = new ArrayList<>();
    for (ColourTheme theme : values()) {
      if (theme.isAvailable(sdkInt)) list.add(theme);
    }
    return Collections.unmodifiableList(list);
  }
}
