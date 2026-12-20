package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** Local (JVM) tests for {@link PrivacyPrefs}. */
public class PrivacyPrefsTest {
  private static final long DAY = PrivacyPrefs.DAY_MILLIS;

  private final Map<String, Object> mMap = new HashMap<>();
  private final PrivacyPrefs mPrefs = new PrivacyPrefs(new PrivacyPrefs.Store() {
    @Nullable
    @Override
    public Object get(@NonNull String key) {
      return mMap.get(key);
    }

    @Override
    public void put(@NonNull String key, @NonNull Object value) {
      mMap.put(key, value);
    }
  });

  @Test
  public void defaults() {
    assertTrue(mPrefs.isKeyboardLearningOff());
    assertEquals(0L, mPrefs.getLastBackupAt());
    assertEquals(30, mPrefs.getBackupReminderDays());
    assertEquals("default", mPrefs.getLauncherAlias());
    assertEquals(-1L, mPrefs.daysSinceLastBackup(5 * DAY));
  }

  @Test
  public void valuesRoundTripUnderTheirKeys() {
    mPrefs.setKeyboardLearningOff(false);
    mPrefs.setLastBackupAt(1234L);
    mPrefs.setBackupReminderDays(7);
    mPrefs.setLauncherAlias("notes");
    assertFalse(mPrefs.isKeyboardLearningOff());
    assertEquals(1234L, mPrefs.getLastBackupAt());
    assertEquals(7, mPrefs.getBackupReminderDays());
    assertEquals("notes", mPrefs.getLauncherAlias());
    assertEquals(Boolean.FALSE, mMap.get("keyboard_learning_off"));
    assertEquals(1234L, mMap.get("last_backup_at"));
    // A String, so a ListPreference can edit it.
    assertEquals("7", mMap.get("backup_reminder_days"));
    assertEquals("notes", mMap.get("launcher_alias"));
  }

  @Test
  public void toleratesOtherTypesAndBadValues() {
    mMap.put("backup_reminder_days", 14);
    assertEquals(14, mPrefs.getBackupReminderDays());
    mMap.put("backup_reminder_days", "abc");
    assertEquals(30, mPrefs.getBackupReminderDays());
    mMap.put("backup_reminder_days", "-3");
    assertEquals(30, mPrefs.getBackupReminderDays());
    mMap.put("backup_reminder_days", "0");
    assertEquals(0, mPrefs.getBackupReminderDays());
    mMap.put("last_backup_at", "oops");
    assertEquals(0L, mPrefs.getLastBackupAt());
    mMap.put("keyboard_learning_off", 5);
    assertTrue(mPrefs.isKeyboardLearningOff());
    mMap.put("launcher_alias", "  ");
    assertEquals("default", mPrefs.getLauncherAlias());
  }

  @Test
  public void daysSinceLastBackup() {
    mPrefs.setLastBackupAt(10 * DAY);
    assertEquals(0L, mPrefs.daysSinceLastBackup(10 * DAY + 5));
    assertEquals(3L, mPrefs.daysSinceLastBackup(13 * DAY + 1));
    assertEquals(0L, mPrefs.daysSinceLastBackup(DAY)); // clock went backwards
  }

  @Test
  public void backupDueRule() {
    assertTrue(PrivacyPrefs.isBackupDue(0, 30, 100 * DAY));
    assertFalse(PrivacyPrefs.isBackupDue(0, 0, 100 * DAY));
    assertFalse(PrivacyPrefs.isBackupDue(70 * DAY + 1, 30, 100 * DAY));
    assertTrue(PrivacyPrefs.isBackupDue(70 * DAY, 30, 100 * DAY));
    assertFalse(PrivacyPrefs.isBackupDue(200 * DAY, 30, 100 * DAY));
    mPrefs.setLastBackupAt(DAY);
    mPrefs.setBackupReminderDays(1);
    assertTrue(mPrefs.isBackupDue(2 * DAY));
    assertFalse(mPrefs.isBackupDue(2 * DAY - 1));
  }

  // --- In-app backup reminder ---------------------------------------------------------------------

  @Test
  public void reminder_offNeverShows() {
    assertFalse(PrivacyPrefs.shouldShowBackupReminder(0, 1, 0, 0, 400 * DAY));
  }

  @Test
  public void reminder_dueFromLastBackup() {
    long last = 10 * DAY;
    assertFalse(PrivacyPrefs.shouldShowBackupReminder(last, 1, 0, 30, last + 29 * DAY));
    assertTrue(PrivacyPrefs.shouldShowBackupReminder(last, 1, 0, 30, last + 30 * DAY));
  }

  @Test
  public void reminder_withoutBackup_countsFromAnchor() {
    long anchor = 100 * DAY;
    assertFalse(PrivacyPrefs.shouldShowBackupReminder(0, anchor, 0, 7, anchor + 6 * DAY));
    assertTrue(PrivacyPrefs.shouldShowBackupReminder(0, anchor, 0, 7, anchor + 7 * DAY));
    // No anchor: never due without a backup.
    assertFalse(PrivacyPrefs.shouldShowBackupReminder(0, 0, 0, 7, anchor));
  }

  @Test
  public void reminder_atMostOncePerDay() {
    long now = 100 * DAY;
    long last = now - 40 * DAY;
    assertFalse(PrivacyPrefs.shouldShowBackupReminder(last, 1, now - DAY + 1, 30, now));
    assertTrue(PrivacyPrefs.shouldShowBackupReminder(last, 1, now - DAY, 30, now));
    // Clock moved back before the last showing: show again rather than never.
    assertTrue(PrivacyPrefs.shouldShowBackupReminder(last, 1, now + DAY, 30, now));
  }

  @Test
  public void reminder_storedValues_firstCheckSetsAnchor() {
    long now = 50 * DAY;
    assertFalse(mPrefs.shouldShowBackupReminder(now));
    assertEquals(now, mMap.get(PrivacyPrefs.KEY_REMINDER_ANCHOR_AT));
    // Never backed up: due 30 days (the default) after the anchor.
    assertFalse(mPrefs.shouldShowBackupReminder(now + 29 * DAY));
    assertTrue(mPrefs.shouldShowBackupReminder(now + 30 * DAY));
    mPrefs.markBackupReminderShown(now + 30 * DAY);
    assertFalse(mPrefs.shouldShowBackupReminder(now + 30 * DAY + 1));
    assertTrue(mPrefs.shouldShowBackupReminder(now + 31 * DAY));
    // A fresh backup stops it.
    mPrefs.setLastBackupAt(now + 31 * DAY);
    assertFalse(mPrefs.shouldShowBackupReminder(now + 32 * DAY));
  }
}
