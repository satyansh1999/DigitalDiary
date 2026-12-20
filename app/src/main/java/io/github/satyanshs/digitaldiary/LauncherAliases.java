package io.github.satyanshs.digitaldiary;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

/**
 * Disguised launcher icon and name (Settings &rarr; Privacy &rarr; App icon).
 *
 * <p>The app has no launcher intent filter on {@link LockScreenActivity} itself. Instead
 * AndroidManifest.xml declares one {@code <activity-alias>} per {@link Option}, each targeting
 * {@link LockScreenActivity} with its own label and icon. Exactly one is enabled: on a fresh
 * install that is the default alias ({@code android:enabled="true"}; the others are
 * {@code false}). {@link #apply} switches with
 * {@link PackageManager#setComponentEnabledSetting} and {@link PackageManager#DONT_KILL_APP},
 * enabling the new alias before disabling the old one so there is never no launcher entry, and
 * mirrors the choice in {@link PrivacyPrefs#KEY_LAUNCHER_ALIAS}.
 *
 * <p>The source of truth is the component state ({@link #current}), not the preference: component
 * states can outlive cleared app data.
 *
 * <p>{@link #applyTaskDescription(Activity)} labels the task in Recents with the chosen alias's
 * name and icon (otherwise Recents would show the application's own label once
 * {@link MainActivity} is the task root).
 *
 * <p>Limits (documented in docs/SECURITY.md): the system Settings &rarr; Apps list, the
 * uninstall dialog and the package name still say Digital Diary.
 */
public final class LauncherAliases {

  /** Component enabled states, same values as {@link PackageManager}'s constants. */
  @VisibleForTesting static final int STATE_DEFAULT = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
  @VisibleForTesting static final int STATE_ENABLED = PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
  @VisibleForTesting static final int STATE_DISABLED = PackageManager.COMPONENT_ENABLED_STATE_DISABLED;

  /** Namespace that the manifest's relative alias names (".LauncherNotes") resolve against. */
  private static final String ALIAS_PACKAGE = "io.github.satyanshs.digitaldiary.";

  /** One launcher look. {@link #key} is stored in {@link PrivacyPrefs#KEY_LAUNCHER_ALIAS}. */
  public enum Option {
    DEFAULT(PrivacyPrefs.ALIAS_DEFAULT, "LauncherDefault", R.string.app_name,
        R.mipmap.ic_launcher, true),
    NOTES("notes", "LauncherNotes", R.string.launcher_label_notes,
        R.mipmap.ic_launcher_notes, false),
    CALCULATOR("calculator", "LauncherCalculator", R.string.launcher_label_calculator,
        R.mipmap.ic_launcher_calculator, false),
    WEATHER("weather", "LauncherWeather", R.string.launcher_label_weather,
        R.mipmap.ic_launcher_weather, false);

    /** Stored preference value (also the ListPreference entry value). */
    @NonNull public final String key;
    /** Simple class name of the {@code <activity-alias>} (same package as the app). */
    @NonNull public final String aliasName;
    @StringRes public final int label;
    @DrawableRes public final int icon;
    /** {@code android:enabled} of the alias in the manifest. */
    public final boolean enabledInManifest;

    Option(@NonNull String key, @NonNull String aliasName, @StringRes int label,
           @DrawableRes int icon, boolean enabledInManifest) {
      this.key = key;
      this.aliasName = aliasName;
      this.label = label;
      this.icon = icon;
      this.enabledInManifest = enabledInManifest;
    }
  }

  private LauncherAliases() {}

  /** @return the option stored under {@code key}, or {@link Option#DEFAULT} if unknown. */
  @NonNull
  public static Option fromKey(@Nullable String key) {
    if (key != null) {
      for (Option option : Option.values()) {
        if (option.key.equals(key.trim())) return option;
      }
    }
    return Option.DEFAULT;
  }

  /**
   * Pure rule: the component state each alias should get so that only {@code chosen} is enabled.
   * Aliases whose manifest default already matches go back to {@link #STATE_DEFAULT}, so choosing
   * the default icon restores the fresh-install state.
   *
   * @return states indexed by {@link Option#ordinal()}
   */
  @NonNull
  @VisibleForTesting
  static int[] targetStates(@NonNull Option chosen) {
    Option[] options = Option.values();
    int[] states = new int[options.length];
    for (Option option : options) {
      boolean enable = option == chosen;
      states[option.ordinal()] = enable == option.enabledInManifest
          ? STATE_DEFAULT
          : (enable ? STATE_ENABLED : STATE_DISABLED);
    }
    return states;
  }

  /**
   * Pure rule: the enabled option given each alias's component state (indexed by ordinal). The
   * first enabled one wins; {@link Option#DEFAULT} if none is (which {@link #apply} never leaves).
   */
  @NonNull
  @VisibleForTesting
  static Option currentFromStates(@NonNull int[] states) {
    for (Option option : Option.values()) {
      int state = states[option.ordinal()];
      boolean enabled = state == STATE_ENABLED
          || (state == STATE_DEFAULT && option.enabledInManifest);
      if (enabled) return option;
    }
    return Option.DEFAULT;
  }

  @NonNull
  private static ComponentName component(@NonNull Context context, @NonNull Option option) {
    return new ComponentName(context.getPackageName(), ALIAS_PACKAGE + option.aliasName);
  }

  /** @return the launcher look that is enabled now. */
  @NonNull
  public static Option current(@NonNull Context context) {
    PackageManager pm = context.getPackageManager();
    Option[] options = Option.values();
    int[] states = new int[options.length];
    for (Option option : options) {
      try {
        states[option.ordinal()] = pm.getComponentEnabledSetting(component(context, option));
      } catch (IllegalArgumentException missing) {
        states[option.ordinal()] = STATE_DISABLED;
      }
    }
    return currentFromStates(states);
  }

  /**
   * Makes {@code chosen} the only enabled launcher entry, without killing the app, and stores it
   * in {@link PrivacyPrefs}. The launcher may take a few seconds to show the change.
   */
  public static void apply(@NonNull Context context, @NonNull Option chosen) {
    PackageManager pm = context.getPackageManager();
    int[] states = targetStates(chosen);
    // Enable first, then disable the rest, so the app always has a launcher entry.
    for (int pass = 0; pass < 2; pass++) {
      for (Option option : Option.values()) {
        boolean isChosen = option == chosen;
        if ((pass == 0) != isChosen) continue;
        pm.setComponentEnabledSetting(component(context, option), states[option.ordinal()],
            PackageManager.DONT_KILL_APP);
      }
    }
    PrivacyPrefs.get(context).setLauncherAlias(chosen.key);
  }

  /**
   * Shows the enabled alias's name and icon for this task in Recents. Call from each Activity's
   * {@code onCreate} that can be a task root ({@link LockScreenActivity}, {@link MainActivity}),
   * and again after {@link #apply}.
   */
  public static void applyTaskDescription(@NonNull Activity activity) {
    Option option = current(activity);
    String label = activity.getString(option.label);
    ActivityManager.TaskDescription description;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      description = new ActivityManager.TaskDescription(label, option.icon);
    } else {
      description = new ActivityManager.TaskDescription(label, iconBitmap(activity, option.icon));
    }
    activity.setTaskDescription(description);
  }

  @Nullable
  private static Bitmap iconBitmap(@NonNull Context context, @DrawableRes int icon) {
    Drawable drawable = ContextCompat.getDrawable(context, icon);
    if (drawable == null) return null;
    int size = context.getResources().getDimensionPixelSize(android.R.dimen.app_icon_size);
    Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(bitmap);
    drawable.setBounds(0, 0, size, size);
    drawable.draw(canvas);
    return bitmap;
  }
}
