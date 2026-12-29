package io.github.satyanshs.digitaldiary;

import android.app.Application;

/**
 * Custom {@link Application} (registered via {@code android:name} in AndroidManifest.xml).
 * Runs once per process, before any Activity is created, and:
 * <ul>
 *   <li>initialises the {@link DiaryRepository} singleton before any Activity, Fragment or
 *       {@link AppViewModel} asks for it;</li>
 *   <li>starts {@link AppLock}'s foreground/background tracking, which re-locks the diary when
 *       the app returns from the background;</li>
 *   <li>applies the light/dark theme chosen in Settings ({@link ThemePrefs}) before any
 *       Activity is created;</li>
 *   <li>starts {@link Upkeep}, which empties the trash and makes automatic backups.</li>
 * </ul>
 */
public class DiaryApplication extends Application {
  /**
   * Runs once per process, before any Activity is created. Initialises the repository/DB and
   * the app lock, and applies the saved theme.
   */
  @java.lang.Override
  public void onCreate() {
    super.onCreate();
    DiaryRepository.init(this);
    AutoBackup.init(this);
    Upkeep.init(this);
    AppLock.init();
    ThemePrefs.applySaved(this);
    // Alarms are dropped by a force stop; re-arm the daily writing reminder if it is on.
    if (WritingReminder.isEnabled(this)) WritingReminder.reschedule(this);
  }
}
