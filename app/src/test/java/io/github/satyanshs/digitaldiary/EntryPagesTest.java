package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** JVM tests for {@link EntryPages}: what one can swipe through on the reading screen. */
public class EntryPagesTest {

  private static final UUID A = new UUID(1, -1), B = new UUID(2, 2), C = new UUID(3, 3),
      D = new UUID(4, 4);
  private static final List<UUID> DIARY = Arrays.asList(A, B, C, D);

  @Test
  public void wholeDiaryOldestFirst() {
    EntryPages pages = EntryPages.of(DIARY, null, B, null);
    assertEquals(DIARY, pages.ids);
    assertEquals(A, pages.id(-1));
    assertEquals(B, pages.id(0));
    assertEquals(C, pages.id(1));
    assertNull(pages.at(0).id(-1));
    assertNull(pages.at(3).id(1));
  }

  @Test
  public void foundEntriesInTheOrderOfTheDiary() {
    // Search lists the latest first.
    EntryPages pages = EntryPages.of(DIARY, Arrays.asList(D, C, A), C, null);
    assertEquals(Arrays.asList(A, C, D), pages.ids);
    assertEquals(1, pages.index);
  }

  @Test
  public void foundEntriesThatWereDeletedAreLeftOut() {
    EntryPages pages = EntryPages.of(Arrays.asList(A, B, C), Arrays.asList(D, C, A), C, null);
    assertEquals(Arrays.asList(A, C), pages.ids);
  }

  @Test
  public void changedDateMovesTheEntryShown() {
    EntryPages before = EntryPages.of(DIARY, null, B, null);
    EntryPages after = EntryPages.of(Arrays.asList(A, C, D, B), null, B, before);
    assertEquals(3, after.index);
    assertEquals(D, after.id(-1));
    assertNull(after.id(1));
  }

  @Test
  public void deletedEntryIsReplacedByItsNeighbour() {
    EntryPages before = EntryPages.of(DIARY, null, B, null);
    assertEquals(C, EntryPages.of(Arrays.asList(A, C, D), null, B, before).id(0));
    assertEquals(A, EntryPages.of(Collections.singletonList(A), null, B, before).id(0));
    assertTrue(EntryPages.of(Collections.<UUID>emptyList(), null, B, before).isEmpty());
    assertTrue(EntryPages.of(DIARY, null, new UUID(9, 9), null).isEmpty());
  }

  @Test
  public void packKeepsIdsAndOrder() {
    assertEquals(DIARY, EntryPages.unpack(EntryPages.pack(DIARY)));
    assertNull(EntryPages.unpack(null));
    assertArrayEquals(new long[]{1, -1}, EntryPages.pack(Collections.singletonList(A)));
  }
}
