package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Local (JVM) tests for {@link ColourTheme}. */
public class ColourThemeTest {

  @Test
  public void storedValuesMapBack() {
    for (ColourTheme theme : ColourTheme.values()) {
      assertEquals(theme, ColourTheme.fromValue(theme.value, 34));
    }
  }

  @Test
  public void missingOrUnknownMeansDefault() {
    assertEquals(ColourTheme.INDIGO, ColourTheme.DEFAULT);
    assertEquals(ColourTheme.DEFAULT, ColourTheme.fromValue(null, 34));
    assertEquals(ColourTheme.DEFAULT, ColourTheme.fromValue("", 34));
    assertEquals(ColourTheme.DEFAULT, ColourTheme.fromValue("sepia", 34));
    assertEquals(ColourTheme.DEFAULT, ColourTheme.fromValue("NORD", 34));
  }

  @Test
  public void wallpaperNeedsAndroid12() {
    assertEquals(ColourTheme.WALLPAPER, ColourTheme.fromValue("wallpaper", 31));
    assertEquals(ColourTheme.DEFAULT, ColourTheme.fromValue("wallpaper", 30));
    assertTrue(ColourTheme.available(31).contains(ColourTheme.WALLPAPER));
    assertFalse(ColourTheme.available(30).contains(ColourTheme.WALLPAPER));
    assertEquals(ColourTheme.values().length - 1, ColourTheme.available(21).size());
  }

  @Test
  public void availableKeepsPickerOrderWithDefaultFirst() {
    List<ColourTheme> themes = ColourTheme.available(35);
    assertEquals(ColourTheme.values().length, themes.size());
    assertEquals(ColourTheme.DEFAULT, themes.get(0));
  }

  @Test
  public void valuesAreUniqueAndPalettesHaveOverlays() {
    Set<String> stored = new HashSet<>();
    for (ColourTheme theme : ColourTheme.values()) {
      assertTrue(theme.value, stored.add(theme.value));
      boolean needsOverlay = theme != ColourTheme.INDIGO && theme != ColourTheme.WALLPAPER;
      assertEquals(theme.value, needsOverlay, theme.overlay != 0);
      assertNotEquals(0, theme.label);
      assertNotEquals(0, theme.summary);
    }
  }
}
