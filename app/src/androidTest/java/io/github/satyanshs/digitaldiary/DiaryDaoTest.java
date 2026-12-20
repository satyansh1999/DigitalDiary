package io.github.satyanshs.digitaldiary;

import static io.github.satyanshs.digitaldiary.LiveDataTestUtil.await;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Instrumented tests of the v5 queries of {@link DiaryEntryDAO} on an in-memory database. */
@RunWith(AndroidJUnit4.class)
public class DiaryDaoTest {
  private static final UUID FG = DiaryEntry.FOLDER_GROUP;

  private DiaryRoomDatabase mDb;
  private DiaryEntryDAO mDao;

  @Before
  public void setUp() {
    Context context = ApplicationProvider.getApplicationContext();
    mDb = Room.inMemoryDatabaseBuilder(context, DiaryRoomDatabase.class)
        .addCallback(DiaryRoomDatabase.SECURE_DELETE)
        .allowMainThreadQueries()
        .build();
    mDao = mDb.diaryEntryDao();
  }

  @After
  public void tearDown() {
    mDb.close();
  }

  private DiaryEntry folder(int month, int year) {
    DiaryEntry f = new DiaryEntry();
    f.setMonth(month);
    f.setYear(year);
    f.setDay(1);
    mDao.insert(f);
    return f;
  }

  private DiaryEntry entry(DiaryEntry folder, int day, String title, String text) {
    DiaryEntry e = new DiaryEntry();
    e.setGroup(folder.getId());
    e.setDay(day);
    e.setMonth(folder.getMonth());
    e.setYear(folder.getYear());
    e.setDesc(title);
    e.setText(text);
    mDao.insert(e);
    return e;
  }

  private static Set<UUID> ids(List<EntryPreview> previews) {
    Set<UUID> ids = new HashSet<>();
    for (EntryPreview p : previews) ids.add(p.id);
    return ids;
  }

  private List<EntryPreview> search(String query, SearchFilter f) throws Exception {
    return await(mDao.search(SearchQuery.containsPattern(query), f.favoritesOnly, f.mood, f.year,
        FG));
  }

  @Test
  public void searchMatchesTitleAndTextCaseInsensitively() throws Exception {
    DiaryEntry march = folder(2, 2024);
    DiaryEntry a = entry(march, 3, "Beach Day", "sunny");
    DiaryEntry b = entry(march, 4, "Work", "Went to the BEACH after work");
    entry(march, 5, "Other", "nothing");

    List<EntryPreview> hits = search("beach", SearchFilter.NONE);
    assertEquals(new HashSet<>(Arrays.asList(a.getId(), b.getId())), ids(hits));
    // Newest first.
    assertEquals(b.getId(), hits.get(0).id);
    assertEquals("Work", hits.get(0).title);
  }

  @Test
  public void searchTreatsWildcardsAndEscapeLiterally() throws Exception {
    DiaryEntry march = folder(2, 2024);
    DiaryEntry pct = entry(march, 3, "", "50% off");
    DiaryEntry underscore = entry(march, 4, "", "snake_case");
    DiaryEntry backslash = entry(march, 5, "", "C:\\dir");
    entry(march, 6, "", "500 offers snakeXcase C:dir");

    assertEquals(new HashSet<>(Arrays.asList(pct.getId())), ids(search("0%", SearchFilter.NONE)));
    assertEquals(new HashSet<>(Arrays.asList(underscore.getId())),
        ids(search("e_c", SearchFilter.NONE)));
    assertEquals(new HashSet<>(Arrays.asList(backslash.getId())),
        ids(search(":\\d", SearchFilter.NONE)));
  }

  @Test
  public void searchExcludesFoldersAndAppliesFilters() throws Exception {
    DiaryEntry march = folder(2, 2024);
    DiaryEntry may23 = folder(4, 2023);
    DiaryEntry fav = entry(march, 3, "t", "x");
    fav.setFavorite(true);
    fav.setMood(5);
    mDao.update(fav);
    DiaryEntry plain = entry(march, 4, "t", "x");
    DiaryEntry old = entry(may23, 9, "t", "x");
    old.setMood(2);
    mDao.update(old);

    assertEquals(3, search("", SearchFilter.NONE).size());
    assertEquals(new HashSet<>(Arrays.asList(fav.getId())),
        ids(search("", SearchFilter.NONE.withFavoritesOnly(true))));
    assertEquals(new HashSet<>(Arrays.asList(old.getId())),
        ids(search("x", SearchFilter.NONE.withMood(2))));
    assertEquals(new HashSet<>(Arrays.asList(fav.getId(), plain.getId())),
        ids(search("", SearchFilter.NONE.withYear(2024))));
    assertEquals(0, search("", SearchFilter.NONE.withYear(2024).withMood(2)).size());
  }

  @Test
  public void previewsAreTruncatedAndOrderedWithTieBreak() throws Exception {
    DiaryEntry march = folder(2, 2024);
    StringBuilder longText = new StringBuilder();
    for (int i = 0; i < 1000; i++) longText.append('a');
    DiaryEntry second = new DiaryEntry();
    second.setGroup(march.getId());
    second.setDay(7);
    second.setMonth(2);
    second.setYear(2024);
    second.setCreatedAt(2000);
    second.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    second.setText(longText.toString());
    mDao.insert(second);
    DiaryEntry first = new DiaryEntry();
    first.setGroup(march.getId());
    first.setDay(7);
    first.setMonth(2);
    first.setYear(2024);
    first.setCreatedAt(1000);
    first.setId(UUID.fromString("ffffffff-0000-0000-0000-000000000001"));
    first.setDesc("first");
    mDao.insert(first);
    DiaryEntry earlier = entry(march, 2, "", "short");

    List<EntryPreview> list = await(mDao.getEntryPreviewsInFolder(march.getId()));
    assertEquals(3, list.size());
    assertEquals(earlier.getId(), list.get(0).id);
    assertEquals(first.getId(), list.get(1).id);
    assertEquals(second.getId(), list.get(2).id);
    assertEquals(EntryPreview.PREVIEW_LENGTH, list.get(2).preview.length());
    assertEquals("first", list.get(1).title);
    assertEquals(march.getId(), list.get(0).group);
    assertEquals(1000L, list.get(1).createdAt);
  }

  @Test
  public void onThisDayReturnsEarlierYearsOnly() throws Exception {
    DiaryEntry f22 = folder(5, 2022);
    DiaryEntry f23 = folder(5, 2023);
    DiaryEntry f24 = folder(5, 2024);
    DiaryEntry e22 = entry(f22, 10, "", "");
    DiaryEntry e23 = entry(f23, 10, "", "");
    entry(f23, 11, "", "");
    entry(f24, 10, "", "");

    List<EntryPreview> list = await(mDao.onThisDay(5, 10, 2024, FG));
    assertEquals(2, list.size());
    assertEquals(e23.getId(), list.get(0).id);
    assertEquals(e22.getId(), list.get(1).id);
  }

  @Test
  public void entryDaysInMonthIgnoresFoldersAndCountsByEntryDate() throws Exception {
    DiaryEntry march = folder(2, 2024);
    DiaryEntry april = folder(3, 2024);
    entry(march, 5, "", "");
    entry(march, 5, "", "");
    entry(march, 20, "", "");
    // An entry dated in March but kept in the April folder still counts for March.
    DiaryEntry moved = entry(april, 9, "", "");
    moved.setMonth(2);
    mDao.update(moved);

    List<Integer> days = await(mDao.entryDaysInMonth(2024, 2, FG));
    // Folder rows have day 1 and must not show up.
    assertEquals(Arrays.asList(5, 9, 20), days);
    assertTrue(await(mDao.entryDaysInMonth(2024, 3, FG)).isEmpty());
  }

  @Test
  public void statsRowsCountCharsAndWords() throws Exception {
    DiaryEntry march = folder(2, 2024);
    DiaryEntry e = entry(march, 3, "title", "  one two\nthree  ");
    e.setMood(4);
    e.setFavorite(true);
    mDao.update(e);
    entry(march, 4, "", "");

    List<EntryStat> stats = await(mDao.statsRows(FG));
    assertEquals(2, stats.size());
    EntryStat s = stats.get(0);
    assertEquals(3, s.day);
    assertEquals(2, s.month);
    assertEquals(2024, s.year);
    assertEquals(Integer.valueOf(4), s.mood);
    assertTrue(s.favorite);
    assertEquals(17, s.charCount);
    assertEquals(3, s.wordCount);
    assertEquals(0, stats.get(1).wordCount);
    assertEquals(0, stats.get(1).charCount);
  }

  @Test
  public void setFavoriteChangesOnlyTheStar() {
    DiaryEntry march = folder(2, 2024);
    DiaryEntry e = entry(march, 3, "t", "x");
    assertEquals(1, mDao.setFavorite(e.getId(), true));
    assertTrue(mDao.getEntryNow(e.getId()).isFavorite());
    assertEquals(1, mDao.setFavorite(e.getId(), false));
    assertFalse(mDao.getEntryNow(e.getId()).isFavorite());
    assertEquals(0, mDao.setFavorite(UUID.randomUUID(), true));
  }

  @Test
  public void deleteFolderForUndoThenRestore() {
    DiaryEntry march = folder(2, 2024);
    DiaryEntry other = folder(3, 2024);
    DiaryEntry a = entry(march, 3, "a", "x");
    a.setCreatedAt(123);
    a.setMood(3);
    a.setFavorite(true);
    mDao.update(a);
    entry(march, 4, "b", "y");
    entry(other, 5, "c", "z");
    mDao.upsertDraft(new EntryDraft(march.getId(), null));

    List<DiaryEntry> deleted = mDao.deleteFolderReturningRows(march.getId());
    assertEquals(3, deleted.size());
    assertEquals(2, mDao.getAllEntriesNow().size());
    assertNull(mDao.getLatestDraftNow());

    List<Long> rowIds = mDao.insertAllIgnoringConflicts(new ArrayList<>(deleted));
    assertEquals(3, rowIds.size());
    assertEquals(5, mDao.getAllEntriesNow().size());
    DiaryEntry back = mDao.getEntryNow(a.getId());
    assertEquals(123L, back.getCreatedAt());
    assertEquals(Integer.valueOf(3), back.getMood());
    assertTrue(back.isFavorite());
  }

  @Test
  public void draftsAreReplacedPerTarget() {
    UUID folder = UUID.randomUUID();
    UUID entryId = UUID.randomUUID();
    EntryDraft d1 = new EntryDraft(folder, null);
    d1.text = "first";
    d1.updatedAt = 1;
    mDao.upsertDraft(d1);
    EntryDraft d2 = new EntryDraft(folder, null);
    d2.text = "second";
    d2.mood = 2;
    d2.updatedAt = 2;
    mDao.upsertDraft(d2);
    EntryDraft d3 = new EntryDraft(folder, entryId);
    d3.text = "edit";
    d3.updatedAt = 3;
    mDao.upsertDraft(d3);

    EntryDraft read = mDao.getDraftNow(EntryDraft.keyFor(folder, null));
    assertNotNull(read);
    assertEquals("second", read.text);
    assertEquals(Integer.valueOf(2), read.mood);
    assertNull(read.entryId);
    assertEquals(folder, read.folderId);
    assertEquals(entryId, mDao.getLatestDraftNow().entryId);

    mDao.deleteDraftsForEntry(entryId);
    assertEquals("second", mDao.getLatestDraftNow().text);
    mDao.deleteDraft(EntryDraft.keyFor(folder, null));
    assertNull(mDao.getLatestDraftNow());
  }

  @Test
  public void deleteEverythingClearsBothTables() {
    DiaryEntry march = folder(2, 2024);
    entry(march, 3, "a", "x");
    mDao.upsertDraft(new EntryDraft(march.getId(), null));
    mDao.deleteEverything();
    assertTrue(mDao.getAllEntriesNow().isEmpty());
    assertNull(mDao.getLatestDraftNow());
  }

  @Test
  public void nullGroupRoundTrips() {
    DiaryEntry e = new DiaryEntry();
    e.setGroup(null);
    mDao.insert(e);
    assertNull(mDao.getEntryNow(e.getId()).getGroup());
  }

  @Test
  public void legacyEntriesOnTheSameDayKeepInsertionOrder() throws Exception {
    DiaryEntry may = folder(4, 2019);
    // Pre-v5 rows: created_at 0. Inserted z..., then a...: the id text would reverse them.
    DiaryEntry written1 = new DiaryEntry();
    written1.setGroup(may.getId());
    written1.setDay(9); written1.setMonth(4); written1.setYear(2019);
    written1.setId(UUID.fromString("ffffffff-0000-0000-0000-000000000009"));
    mDao.insert(written1);
    DiaryEntry written2 = new DiaryEntry();
    written2.setGroup(may.getId());
    written2.setDay(9); written2.setMonth(4); written2.setYear(2019);
    written2.setId(UUID.fromString("00000000-0000-0000-0000-000000000009"));
    mDao.insert(written2);

    List<EntryPreview> list = await(mDao.getEntryPreviewsInFolder(may.getId()));
    assertEquals(written1.getId(), list.get(0).id);
    assertEquals(written2.getId(), list.get(1).id);
    assertTrue(list.get(0).rowId < list.get(1).rowId);
    // Newest-first queries reverse it.
    List<EntryPreview> newest = await(mDao.search("%", false, null, null, DiaryEntry.FOLDER_GROUP));
    assertEquals(written2.getId(), newest.get(0).id);
    // The in-memory comparator agrees with SQL.
    List<EntryPreview> copy = new ArrayList<>(list);
    java.util.Collections.reverse(copy);
    java.util.Collections.sort(copy, EntryDateComparator.PREVIEWS);
    assertEquals(written1.getId(), copy.get(0).id);
  }

  @Test
  public void countsUsePlainCountIncludingOrphans() {
    DiaryEntry march = folder(2, 2024);
    folder(3, 2024);
    entry(march, 3, "a", "x");
    DiaryEntry orphan = new DiaryEntry();
    orphan.setGroup(UUID.randomUUID());
    mDao.insert(orphan);
    DiaryEntry nullGroup = new DiaryEntry();
    nullGroup.setGroup(null);
    mDao.insert(nullGroup);
    assertEquals(2, mDao.countFoldersNow(DiaryEntry.FOLDER_GROUP));
    assertEquals(3, mDao.countEntriesNow(DiaryEntry.FOLDER_GROUP));
    assertEquals(5, mDao.getAllIdsNow().size());
    assertEquals(2, mDao.getAllFoldersNow(DiaryEntry.FOLDER_GROUP).size());
  }

  @Test
  public void countEntriesOnDay_countsEntriesOfThatDateOnly() {
    DiaryEntry march = folder(2, 2024); // folders are stored with day 1: never counted
    DiaryEntry april = folder(3, 2024);
    entry(march, 1, "a", "x");
    entry(march, 2, "b", "y");
    // Dated 1 March but kept in April's folder: still an entry of that day.
    DiaryEntry moved = entry(april, 5, "c", "z");
    moved.setMonth(2);
    moved.setDay(1);
    mDao.update(moved);
    assertEquals(2, mDao.countEntriesOnDayNow(2024, 2, 1, DiaryEntry.FOLDER_GROUP));
    assertEquals(1, mDao.countEntriesOnDayNow(2024, 2, 2, DiaryEntry.FOLDER_GROUP));
    assertEquals(0, mDao.countEntriesOnDayNow(2024, 3, 1, DiaryEntry.FOLDER_GROUP));
    assertEquals(0, mDao.countEntriesOnDayNow(2023, 2, 1, DiaryEntry.FOLDER_GROUP));
  }
}
