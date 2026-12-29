package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.UUID;

/** Local (JVM) tests for {@link DraftPolicy}. */
public class DraftPolicyTest {

  private static final UUID FOLDER = UUID.randomUUID();

  private static DiaryEntry entry(long updatedAt) {
    DiaryEntry e = new DiaryEntry();
    e.setGroup(FOLDER);
    e.setDesc("Title");
    e.setText("Body");
    e.setYear(2026);
    e.setMonth(11);
    e.setDay(20);
    e.setUpdatedAt(updatedAt);
    return e;
  }

  /** A draft identical to {@code e}, saved at {@code updatedAt}. */
  private static EntryDraft draftOf(DiaryEntry e, long updatedAt) {
    EntryDraft d = EntryDraft.forEntry(e.getId(), FOLDER);
    d.title = e.getDesc();
    d.text = e.getText();
    d.year = e.getYear();
    d.month = e.getMonth();
    d.day = e.getDay();
    d.mood = e.getMood();
    d.favorite = e.isFavorite();
    d.tags = e.getTags();
    d.updatedAt = updatedAt;
    return d;
  }

  @Test
  public void newEntryDraftNeedsContent() {
    assertFalse(DraftPolicy.hasContent(null));
    EntryDraft d = EntryDraft.forNew(EntryDraft.newKey());
    assertFalse(DraftPolicy.hasContent(d));
    d.title = "   ";
    d.text = "\n";
    assertFalse(DraftPolicy.hasContent(d));
    d.text = "x";
    assertTrue(DraftPolicy.hasContent(d));
  }

  @Test
  public void moodOrStarAloneIsContent() {
    EntryDraft d = EntryDraft.forNew(EntryDraft.newKey());
    d.mood = 3;
    assertTrue(DraftPolicy.hasContent(d));
    d.mood = null;
    d.favorite = true;
    assertTrue(DraftPolicy.hasContent(d));
  }

  @Test
  public void noDraftNothingToOffer() {
    assertFalse(DraftPolicy.shouldOfferForEntry(null, entry(100)));
  }

  @Test
  public void olderDraftIsNotOffered() {
    DiaryEntry e = entry(1000);
    EntryDraft d = draftOf(e, 999);
    d.text = "changed";
    assertFalse(DraftPolicy.shouldOfferForEntry(d, e));
    d.updatedAt = 1000;
    assertFalse(DraftPolicy.shouldOfferForEntry(d, e));
  }

  @Test
  public void newerDraftThatDiffersIsOffered() {
    DiaryEntry e = entry(1000);
    EntryDraft d = draftOf(e, 2000);
    d.text = "changed";
    assertTrue(DraftPolicy.shouldOfferForEntry(d, e));
  }

  @Test
  public void newerDraftEqualToEntryIsNotOffered() {
    DiaryEntry e = entry(1000);
    assertFalse(DraftPolicy.shouldOfferForEntry(draftOf(e, 2000), e));
    // null and "" are the same text
    e.setDesc("");
    EntryDraft d = draftOf(e, 2000);
    d.title = null;
    assertFalse(DraftPolicy.shouldOfferForEntry(d, e));
  }

  @Test
  public void unknownEntryTimestampOffersAnyDifferentDraft() {
    DiaryEntry e = entry(0);
    EntryDraft d = draftOf(e, 5);
    assertFalse(DraftPolicy.shouldOfferForEntry(d, e));
    d.day = 21;
    assertTrue(DraftPolicy.shouldOfferForEntry(d, e));
  }

  @Test
  public void eachFieldCounts() {
    DiaryEntry e = entry(1000);
    EntryDraft d = draftOf(e, 2000);
    d.title = "Other";
    assertTrue(DraftPolicy.shouldOfferForEntry(d, e));
    d = draftOf(e, 2000);
    d.month = 10;
    assertTrue(DraftPolicy.shouldOfferForEntry(d, e));
    d = draftOf(e, 2000);
    d.year = 2025;
    assertTrue(DraftPolicy.shouldOfferForEntry(d, e));
    d = draftOf(e, 2000);
    d.mood = 4;
    assertTrue(DraftPolicy.shouldOfferForEntry(d, e));
    d = draftOf(e, 2000);
    d.favorite = true;
    assertTrue(DraftPolicy.shouldOfferForEntry(d, e));
  }

  @Test
  public void tagsAloneAreContentAndAChange() {
    EntryDraft d = EntryDraft.forNew(EntryDraft.newKey());
    d.tags = "family";
    assertTrue(DraftPolicy.hasContent(d));
    DiaryEntry e = entry(100);
    EntryDraft change = draftOf(e, 200);
    assertFalse(DraftPolicy.shouldOfferForEntry(change, e));
    change.tags = "family";
    assertTrue(DraftPolicy.shouldOfferForEntry(change, e));
  }
}
