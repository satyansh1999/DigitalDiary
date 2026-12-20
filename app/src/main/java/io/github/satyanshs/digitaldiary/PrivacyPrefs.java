package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

/**
 * Privacy and protection settings (v5.0), stored in the default SharedPreferences next to the
 * other settings, so {@code res/xml/settings.xml} preferences can bind to the same keys:
 *
 * <ul>
 *   <li>{@link #KEY_KEYBOARD_LEARNING_OFF} (boolean, default {@code true}): entry fields ask the
 *       keyboard not to learn from what is typed ({@code flagNoPersonalizedLearning}).
 *       SwitchPreference-compatible.</li>
 *   <li>{@link #KEY_LAST_BACKUP_AT} (long epoch millis, {@code 0} = never): set by
 *       {@link BackupViewModel} when an export has been written and verified.</li>
 *   <li>{@link #KEY_BACKUP_REMINDER_DAYS} (int days, default {@link #DEFAULT_REMINDER_DAYS},
 *       {@code 0} = reminder off). Stored as a String so a ListPreference can edit it; the getter
 *       also accepts an int.</li>
 *   <li>{@link #KEY_LAUNCHER_ALIAS} (String, default {@link #ALIAS_DEFAULT}): which launcher icon
 *       and name (activity-alias) is enabled; mirrors the component state that
 *       {@link LauncherAliases} sets.</li>
 *   <li>{@link #KEY_REMINDER_SHOWN_AT}, {@link #KEY_REMINDER_ANCHOR_AT} (long epoch millis):
 *       bookkeeping for the in-app backup reminder ({@link #shouldShowBackupReminder(long)}).</li>
 * </ul>
 *
 * <p>The logic is plain Java over a tiny {@link Store} (JVM tests in {@code PrivacyPrefsTest});
 * {@link #get(Context)} wraps the real SharedPreferences. Reads are tolerant: a value of an
 * unexpected type gives the default instead of a {@code ClassCastException}.
 */
public final class PrivacyPrefs {

  public static final String KEY_KEYBOARD_LEARNING_OFF = "keyboard_learning_off";
  public static final String KEY_LAST_BACKUP_AT = "last_backup_at";
  public static final String KEY_BACKUP_REMINDER_DAYS = "backup_reminder_days";
  public static final String KEY_LAUNCHER_ALIAS = "launcher_alias";
  /** Long epoch millis: when the in-app backup reminder was last shown (0 = never). */
  static final String KEY_REMINDER_SHOWN_AT = "backup_reminder_shown_at";
  /**
   * Long epoch millis: when the reminder was first evaluated. Stands in for the last backup
   * until there is one, so a new diary is not reminded on its first day.
   */
  static final String KEY_REMINDER_ANCHOR_AT = "backup_reminder_anchor_at";

  /** Default of {@link #KEY_BACKUP_REMINDER_DAYS}. */
  public static final int DEFAULT_REMINDER_DAYS = 30;
  /** Choices offered in Settings for {@link #KEY_BACKUP_REMINDER_DAYS} (0 = off). */
  static final int[] REMINDER_DAY_CHOICES = {0, 7, 14, 30, 90};
  /** Default of {@link #KEY_LAUNCHER_ALIAS}: the normal DigitalDiary icon and name. */
  public static final String ALIAS_DEFAULT = "default";

  static final long DAY_MILLIS = 24L * 60 * 60 * 1000;

  /** Minimal key/value access, so the logic runs on the JVM. */
  public interface Store {
    /** @return the stored value (Boolean, Integer, Long, String...), or null if absent. */
    @Nullable
    Object get(@NonNull String key);

    /** Stores {@code value} (Boolean, Long or String). */
    void put(@NonNull String key, @NonNull Object value);
  }

  private final Store mStore;

  public PrivacyPrefs(@NonNull Store store) {
    mStore = store;
  }

  /** @return the settings backed by the app's default SharedPreferences. */
  @NonNull
  public static PrivacyPrefs get(@NonNull Context context) {
    final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(
        context.getApplicationContext());
    return new PrivacyPrefs(new Store() {
      @Nullable
      @Override
      public Object get(@NonNull String key) {
        return prefs.getAll().get(key);
      }

      @Override
      public void put(@NonNull String key, @NonNull Object value) {
        SharedPreferences.Editor editor = prefs.edit();
        if (value instanceof Boolean) {
          editor.putBoolean(key, (Boolean) value);
        } else if (value instanceof Long) {
          editor.putLong(key, (Long) value);
        } else {
          editor.putString(key, value.toString());
        }
        editor.apply();
      }
    });
  }

  // --- Keyboard learning -------------------------------------------------------------------------

  /** @return true if entry fields should disable personalised keyboard learning (default). */
  public boolean isKeyboardLearningOff() {
    Object v = mStore.get(KEY_KEYBOARD_LEARNING_OFF);
    if (v instanceof Boolean) return (Boolean) v;
    if (v instanceof String) return !"false".equalsIgnoreCase(((String) v).trim());
    return true;
  }

  public void setKeyboardLearningOff(boolean off) {
    mStore.put(KEY_KEYBOARD_LEARNING_OFF, off);
  }

  // --- Backups -----------------------------------------------------------------------------------

  /** @return when the last verified export finished, epoch millis, or 0 if never. */
  public long getLastBackupAt() {
    long v = asLong(mStore.get(KEY_LAST_BACKUP_AT), 0);
    return Math.max(v, 0);
  }

  public void setLastBackupAt(long epochMillis) {
    mStore.put(KEY_LAST_BACKUP_AT, epochMillis);
  }

  /** @return days between backup reminders, 0 if the reminder is off. */
  public int getBackupReminderDays() {
    long v = asLong(mStore.get(KEY_BACKUP_REMINDER_DAYS), DEFAULT_REMINDER_DAYS);
    if (v < 0 || v > 3650) return DEFAULT_REMINDER_DAYS;
    return (int) v;
  }

  /** @param days days between reminders, 0 = off. Stored as a String (ListPreference). */
  public void setBackupReminderDays(int days) {
    mStore.put(KEY_BACKUP_REMINDER_DAYS, String.valueOf(Math.max(days, 0)));
  }

  /**
   * @return whole days since the last verified export ({@code 0} on the same day or if the clock
   *     went backwards), or {@code -1} if there has never been one
   */
  public long daysSinceLastBackup(long nowMillis) {
    long last = getLastBackupAt();
    if (last == 0) return -1;
    return Math.max(0, (nowMillis - last) / DAY_MILLIS);
  }

  /**
   * Pure reminder rule: due when the reminder is on and the last export is at least
   * {@code reminderDays} old, or there never was one. Callers decide whether an empty diary needs
   * reminding at all.
   */
  public static boolean isBackupDue(long lastBackupAt, int reminderDays, long nowMillis) {
    if (reminderDays <= 0) return false;
    if (lastBackupAt <= 0) return true;
    if (nowMillis < lastBackupAt) return false;
    return nowMillis - lastBackupAt >= reminderDays * DAY_MILLIS;
  }

  /** {@link #isBackupDue(long, int, long)} with the stored values. */
  public boolean isBackupDue(long nowMillis) {
    return isBackupDue(getLastBackupAt(), getBackupReminderDays(), nowMillis);
  }

  /**
   * Pure rule for the in-app reminder Snackbar ({@link MainActivity}): the reminder is on, a
   * backup is due ({@link #isBackupDue(long, int, long)}, measured from the last backup or, if
   * there never was one, from {@code anchorAt}), and it was not shown in the last 24 hours.
   *
   * @param anchorAt when the reminder was first evaluated; 0 = unknown (never due without a backup)
   */
  public static boolean shouldShowBackupReminder(long lastBackupAt, long anchorAt,
                                                 long lastShownAt, int reminderDays, long nowMillis) {
    if (reminderDays <= 0) return false;
    long since = lastBackupAt > 0 ? lastBackupAt : anchorAt;
    if (since <= 0 || !isBackupDue(since, reminderDays, nowMillis)) return false;
    if (lastShownAt > 0 && nowMillis >= lastShownAt && nowMillis - lastShownAt < DAY_MILLIS) {
      return false;
    }
    return true;
  }

  /**
   * {@link #shouldShowBackupReminder(long, long, long, int, long)} with the stored values. The
   * first call records {@code nowMillis} as the anchor, so a diary that has never been backed up
   * is reminded {@code reminderDays} after this app version first checked, not straight away.
   */
  public boolean shouldShowBackupReminder(long nowMillis) {
    long anchor = asLong(mStore.get(KEY_REMINDER_ANCHOR_AT), 0);
    if (anchor <= 0) {
      anchor = nowMillis;
      mStore.put(KEY_REMINDER_ANCHOR_AT, nowMillis);
    }
    return shouldShowBackupReminder(getLastBackupAt(), anchor,
        asLong(mStore.get(KEY_REMINDER_SHOWN_AT), 0), getBackupReminderDays(), nowMillis);
  }

  /** Records that the reminder was shown, so it waits at least a day before the next one. */
  public void markBackupReminderShown(long nowMillis) {
    mStore.put(KEY_REMINDER_SHOWN_AT, nowMillis);
  }

  // --- Launcher alias ----------------------------------------------------------------------------

  /** @return the chosen launcher alias name, {@link #ALIAS_DEFAULT} if none. */
  @NonNull
  public String getLauncherAlias() {
    Object v = mStore.get(KEY_LAUNCHER_ALIAS);
    if (v instanceof String && !((String) v).trim().isEmpty()) return ((String) v).trim();
    return ALIAS_DEFAULT;
  }

  public void setLauncherAlias(@NonNull String alias) {
    mStore.put(KEY_LAUNCHER_ALIAS, alias);
  }

  // ---------------------------------------------------------------------------------------------

  private static long asLong(@Nullable Object v, long def) {
    if (v instanceof Integer) return (Integer) v;
    if (v instanceof Long) return (Long) v;
    if (v instanceof String) {
      try {
        return Long.parseLong(((String) v).trim());
      } catch (NumberFormatException e) {
        return def;
      }
    }
    return def;
  }
}
