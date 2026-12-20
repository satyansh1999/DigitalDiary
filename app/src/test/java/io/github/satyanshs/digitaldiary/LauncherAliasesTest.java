package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

/** Local (JVM) tests for {@link LauncherAliases}' pure rules. */
public class LauncherAliasesTest {
  private static final LauncherAliases.Option[] OPTIONS = LauncherAliases.Option.values();

  @Test
  public void exactlyTheDefaultIsEnabledInTheManifest() {
    int enabled = 0;
    for (LauncherAliases.Option option : OPTIONS) {
      if (option.enabledInManifest) {
        enabled++;
        assertEquals(LauncherAliases.Option.DEFAULT, option);
      }
    }
    assertEquals(1, enabled);
    assertEquals(PrivacyPrefs.ALIAS_DEFAULT, LauncherAliases.Option.DEFAULT.key);
  }

  @Test
  public void keysAndAliasNamesAreUnique() {
    Set<String> keys = new HashSet<>();
    Set<String> names = new HashSet<>();
    for (LauncherAliases.Option option : OPTIONS) {
      assertTrue(keys.add(option.key));
      assertTrue(names.add(option.aliasName));
    }
  }

  @Test
  public void fromKey_unknownOrNullIsDefault() {
    assertEquals(LauncherAliases.Option.DEFAULT, LauncherAliases.fromKey(null));
    assertEquals(LauncherAliases.Option.DEFAULT, LauncherAliases.fromKey("nope"));
    assertEquals(LauncherAliases.Option.NOTES, LauncherAliases.fromKey(" notes "));
    for (LauncherAliases.Option option : OPTIONS) {
      assertEquals(option, LauncherAliases.fromKey(option.key));
    }
  }

  @Test
  public void targetStates_defaultRestoresFreshInstall() {
    int[] states = LauncherAliases.targetStates(LauncherAliases.Option.DEFAULT);
    for (int state : states) assertEquals(LauncherAliases.STATE_DEFAULT, state);
  }

  @Test
  public void targetStates_disguiseEnablesOnlyItself() {
    for (LauncherAliases.Option chosen : OPTIONS) {
      int[] states = LauncherAliases.targetStates(chosen);
      assertEquals(chosen, LauncherAliases.currentFromStates(states));
      int enabled = 0;
      for (LauncherAliases.Option option : OPTIONS) {
        int state = states[option.ordinal()];
        boolean on = state == LauncherAliases.STATE_ENABLED
            || (state == LauncherAliases.STATE_DEFAULT && option.enabledInManifest);
        if (on) enabled++;
      }
      assertEquals("exactly one launcher entry for " + chosen, 1, enabled);
    }
    int[] notes = LauncherAliases.targetStates(LauncherAliases.Option.NOTES);
    assertEquals(LauncherAliases.STATE_DISABLED, notes[LauncherAliases.Option.DEFAULT.ordinal()]);
    assertEquals(LauncherAliases.STATE_ENABLED, notes[LauncherAliases.Option.NOTES.ordinal()]);
    assertEquals(LauncherAliases.STATE_DEFAULT, notes[LauncherAliases.Option.WEATHER.ordinal()]);
  }

  @Test
  public void currentFromStates_noneEnabledFallsBackToDefault() {
    int[] states = new int[OPTIONS.length];
    for (int i = 0; i < states.length; i++) states[i] = LauncherAliases.STATE_DISABLED;
    assertEquals(LauncherAliases.Option.DEFAULT, LauncherAliases.currentFromStates(states));
  }
}
