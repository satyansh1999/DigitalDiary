package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import androidx.appcompat.app.AppCompatDelegate;

import org.junit.Test;

/** Local (JVM) tests for {@link ThemePrefs#nightModeFor}. */
public class ThemePrefsTest {

  @Test
  public void explicitChoices() {
    assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ThemePrefs.nightModeFor(ThemePrefs.LIGHT, 34));
    assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ThemePrefs.nightModeFor(ThemePrefs.DARK, 21));
  }

  @Test
  public void systemDefaultDependsOnAndroidVersion() {
    assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, ThemePrefs.nightModeFor(ThemePrefs.SYSTEM, 29));
    assertEquals(AppCompatDelegate.MODE_NIGHT_AUTO_BATTERY, ThemePrefs.nightModeFor(ThemePrefs.SYSTEM, 28));
  }

  @Test
  public void unknownOrMissingMeansSystemDefault() {
    assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, ThemePrefs.nightModeFor(null, 34));
    assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, ThemePrefs.nightModeFor("sepia", 34));
  }
}
