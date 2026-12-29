package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** JVM tests for {@link StatsLayout} and the names under the bars of {@link StatsBarChartView}. */
public class StatsLayoutTest {

  private static final String FIRST = "totals,years,length,moods,weekdays,words,tags";

  @Test
  public void everythingIsShownAtFirst() {
    StatsLayout layout = StatsLayout.read(null);
    assertEquals(FIRST, layout.write());
    for (StatsLayout.Card card : StatsLayout.Card.values()) assertTrue(layout.isShown(card));
  }

  @Test
  public void hiddenCardsKeepTheirPlace() {
    StatsLayout layout = StatsLayout.read(null).withShown(StatsLayout.Card.MOODS, false);
    assertEquals("totals,years,length,-moods,weekdays,words,tags", layout.write());
    StatsLayout read = StatsLayout.read(layout.write());
    assertFalse(read.isShown(StatsLayout.Card.MOODS));
    assertEquals(StatsLayout.Card.MOODS, read.order().get(3));
    assertEquals(FIRST, read.withShown(StatsLayout.Card.MOODS, true).write());
  }

  @Test
  public void moves() {
    StatsLayout layout = StatsLayout.read("totals,-years,length,moods,weekdays,words,tags");
    assertEquals("-years,length,moods,weekdays,words,tags,totals", layout.move(0, 6).write());
    assertEquals("tags,totals,-years,length,moods,weekdays,words", layout.move(6, 0).write());
  }

  @Test
  public void unknownAndRepeatedCardsAreIgnoredAndMissingOnesAdded() {
    assertEquals("-tags,moods,totals,years,length,weekdays,words",
        StatsLayout.read("-tags,weather,moods,tags,,").write());
  }

  @Test
  public void allHidden() {
    StatsLayout layout = StatsLayout.read(null);
    for (StatsLayout.Card card : StatsLayout.Card.values()) {
      assertFalse(layout.isEverythingHidden());
      layout = layout.withShown(card, false);
    }
    assertTrue(layout.isEverythingHidden());
  }

  @Test
  public void namesUnderBarsNeverOverlap() {
    assertEquals(1, StatsBarChartView.namesEvery(20, 27, 4)); // 12 months
    assertEquals(2, StatsBarChartView.namesEvery(14, 10.5f, 4)); // 31 days: 1, 3, 5
    assertEquals(5, StatsBarChartView.namesEvery(24, 10.5f, 4)); // large font: 1, 6, 11
    assertEquals(9, StatsBarChartView.namesEvery(24, 3.3f, 4)); // a hundred years
    assertEquals(1, StatsBarChartView.namesEvery(24, 0, 4)); // not laid out yet
  }
}
