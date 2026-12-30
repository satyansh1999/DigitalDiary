package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Looper;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Instrumented tests of {@link DiaryRepository}'s callback API on an in-memory database. */
@RunWith(AndroidJUnit4.class)
public class DiaryRepositoryTest {

  private DiaryRoomDatabase mDb;
  private DiaryRepository mRepo;
  private long mNow = 1_000_000L;

  @Before
  public void setUp() {
    Context context = ApplicationProvider.getApplicationContext();
    mDb = Room.inMemoryDatabaseBuilder(context, DiaryRoomDatabase.class).build();
    mRepo = new DiaryRepository(mDb, Executors.newSingleThreadExecutor(), new Clock() {
      @Override
      public long elapsedRealtime() {
        return 0;
      }

      @Override
      public long currentTimeMillis() {
        return mNow;
      }
    });
  }

  @After
  public void tearDown() {
    mDb.close();
  }

  /** Collects one callback result; asserts it arrives on the main thread. */
  private static final class Result<T> implements DiaryRepository.ResultCallback<T> {
    final CountDownLatch latch = new CountDownLatch(1);
    final AtomicReference<T> value = new AtomicReference<>();
    final AtomicReference<Exception> error = new AtomicReference<>();
    volatile boolean onMain;

    @Override
    public void onSuccess(T result) {
      onMain = Looper.myLooper() == Looper.getMainLooper();
      value.set(result);
      latch.countDown();
    }

    @Override
    public void onError(Exception e) {
      onMain = Looper.myLooper() == Looper.getMainLooper();
      error.set(e);
      latch.countDown();
    }

    T get() throws Exception {
      assertTrue("callback not called", latch.await(10, TimeUnit.SECONDS));
      assertTrue("callback not on the main thread", onMain);
      if (error.get() != null) throw error.get();
      return value.get();
    }

    Exception getError() throws Exception {
      assertTrue("callback not called", latch.await(10, TimeUnit.SECONDS));
      assertTrue(onMain);
      return error.get();
    }
  }

  private DiaryEntry newEntry(UUID folder) {
    DiaryEntry e = new DiaryEntry();
    e.setGroup(folder);
    e.setText("x");
    return e;
  }

  @Test
  public void insertStampsTimestampsAndUpdateBumpsUpdatedAt() throws Exception {
    DiaryEntry e = newEntry(UUID.randomUUID());
    Result<DiaryEntry> inserted = new Result<>();
    mRepo.insert(e, inserted);
    inserted.get();
    DiaryEntry stored = mDb.diaryEntryDao().getEntryNow(e.getId());
    assertEquals(1_000_000L, stored.getCreatedAt());
    assertEquals(1_000_000L, stored.getUpdatedAt());

    mNow = 2_000_000L;
    Result<Boolean> updated = new Result<>();
    mRepo.update(stored, updated);
    assertTrue(updated.get());
    stored = mDb.diaryEntryDao().getEntryNow(e.getId());
    assertEquals(1_000_000L, stored.getCreatedAt());
    assertEquals(2_000_000L, stored.getUpdatedAt());
  }

  @Test
  public void reinsertKeepsOriginalTimestamps() throws Exception {
    DiaryEntry e = newEntry(UUID.randomUUID());
    e.setCreatedAt(5);
    e.setUpdatedAt(6);
    Result<DiaryEntry> inserted = new Result<>();
    mRepo.insert(e, inserted);
    inserted.get();
    assertEquals(5L, mDb.diaryEntryDao().getEntryNow(e.getId()).getCreatedAt());
  }

  @Test
  public void updateOfDeletedRowReportsFalse() throws Exception {
    Result<Boolean> updated = new Result<>();
    mRepo.update(newEntry(UUID.randomUUID()), updated);
    assertFalse(updated.get());
  }

  @Test
  public void failedWriteReportsErrorInsteadOfCrashing() throws Exception {
    DiaryEntry e = newEntry(UUID.randomUUID());
    Result<DiaryEntry> first = new Result<>();
    mRepo.insert(e, first);
    first.get();
    Result<DiaryEntry> duplicate = new Result<>();
    mRepo.insert(e, duplicate);
    assertNotNull(duplicate.getError());
    // The executor survives: later writes still work.
    Result<Boolean> deleted = new Result<>();
    mRepo.delete(e, deleted);
    assertTrue(deleted.get());
  }

  @Test
  public void deleteFolderForUndoAndRestore() throws Exception {
    DiaryEntry folder = new DiaryEntry();
    Result<DiaryEntry> r1 = new Result<>();
    mRepo.insert(folder, r1);
    r1.get();
    DiaryEntry e = newEntry(folder.getId());
    Result<DiaryEntry> r2 = new Result<>();
    mRepo.insert(e, r2);
    r2.get();

    Result<List<DiaryEntry>> deleted = new Result<>();
    mRepo.deleteFolderForUndo(folder.getId(), deleted);
    List<DiaryEntry> rows = deleted.get();
    assertEquals(2, rows.size());
    assertNull(mDb.diaryEntryDao().getEntryNow(e.getId()));

    Result<Integer> restored = new Result<>();
    mRepo.restore(rows, restored);
    assertEquals(Integer.valueOf(2), restored.get());
    assertEquals(1_000_000L, mDb.diaryEntryDao().getEntryNow(e.getId()).getCreatedAt());
    assertEquals(0, mDb.diaryEntryDao().countTrashNow());
  }

  @Test
  public void setFavoriteReportsWhetherEntryExists() throws Exception {
    DiaryEntry e = newEntry(UUID.randomUUID());
    Result<DiaryEntry> r = new Result<>();
    mRepo.insert(e, r);
    r.get();
    Result<Boolean> star = new Result<>();
    mRepo.setFavorite(e.getId(), true, star);
    assertTrue(star.get());
    assertTrue(mDb.diaryEntryDao().getEntryNow(e.getId()).isFavorite());
    Result<Boolean> missing = new Result<>();
    mRepo.setFavorite(UUID.randomUUID(), true, missing);
    assertFalse(missing.get());
  }

  private DiaryEntry folderRow(int month, int year) {
    DiaryEntry f = new DiaryEntry();
    f.setMonth(month);
    f.setYear(year);
    return f;
  }

  private DiaryEntry dayRow(UUID group, int day, int month, int year) {
    DiaryEntry e = new DiaryEntry();
    e.setGroup(group);
    e.setDay(day);
    e.setMonth(month);
    e.setYear(year);
    e.setText("x");
    return e;
  }

  private DiaryRepository.ImportResult importRows(List<DiaryEntry> rows) throws Exception {
    Result<DiaryRepository.ImportResult> r = new Result<>();
    mRepo.importEntries(() -> rows, r);
    return r.get();
  }

  @Test
  public void importMergesAMonthTheDiaryAlreadyHas() throws Exception {
    DiaryEntry mine = folderRow(5, 2022);
    Result<DiaryEntry> r = new Result<>();
    mRepo.insert(mine, r);
    r.get();

    DiaryEntry theirs = folderRow(5, 2022);
    DiaryEntry e1 = dayRow(theirs.getId(), 1, 5, 2022);
    DiaryEntry e2 = dayRow(theirs.getId(), 2, 5, 2022);
    DiaryEntry orphan = dayRow(UUID.randomUUID(), 3, 7, 2022);
    DiaryRepository.ImportResult result =
        importRows(java.util.Arrays.asList(theirs, e1, e2, orphan));

    assertEquals(3, result.added);
    assertEquals(0, result.skipped);
    assertEquals(1, result.monthsMerged);
    assertEquals(1, result.monthsCreated);
    DiaryEntryDAO dao = mDb.diaryEntryDao();
    assertNull(dao.getEntryNow(theirs.getId()));
    assertEquals(mine.getId(), dao.getEntryNow(e1.getId()).getGroup());
    assertEquals(mine.getId(), dao.getEntryNow(e2.getId()).getGroup());
    // The orphan got a new, visible folder for August 2022.
    UUID orphanFolder = dao.getEntryNow(orphan.getId()).getGroup();
    DiaryEntry created = dao.getEntryNow(orphanFolder);
    assertTrue(created.isFolder());
    assertEquals(7, created.getMonth());
    assertEquals(2022, created.getYear());
    assertEquals(2, dao.countFoldersNow(DiaryEntry.FOLDER_GROUP));

    // Importing the same file again adds nothing and creates no second card.
    DiaryRepository.ImportResult again =
        importRows(java.util.Arrays.asList(theirs, e1, e2, orphan));
    assertEquals(0, again.added);
    assertEquals(3, again.skipped);
    assertEquals(2, dao.countFoldersNow(DiaryEntry.FOLDER_GROUP));
  }

  @Test
  public void importOfAParsedBackupWithAnEmptyGroupIsVisible() throws Exception {
    String csv = "day,month,year,id,group,desc,text\n"
        + "4,1,2020," + UUID.randomUUID() + ",,title,body\n";
    List<DiaryEntry> rows = DiaryBackup.read(new java.io.StringReader(csv));
    DiaryRepository.ImportResult result = importRows(rows);
    assertEquals(1, result.added);
    assertEquals(1, result.monthsCreated);
    DiaryEntry stored = mDb.diaryEntryDao().getEntryNow(rows.get(0).getId());
    DiaryEntry folder = mDb.diaryEntryDao().getEntryNow(stored.getGroup());
    assertTrue(folder.isFolder());
    assertEquals(1, folder.getMonth());
  }

  @Test
  public void exportCountsOnlyDayEntries() throws Exception {
    DiaryEntry f = folderRow(0, 2021);
    importRows(java.util.Arrays.asList(f, dayRow(f.getId(), 1, 0, 2021),
        dayRow(f.getId(), 2, 0, 2021)));
    final int[] rows = new int[1];
    Result<Integer> exported = new Result<>();
    mRepo.exportEntries(entries -> rows[0] = entries.size(), exported);
    assertEquals(Integer.valueOf(2), exported.get());
    assertEquals(3, rows[0]);
  }

  @Test
  public void countsAndDeleteAll() throws Exception {
    DiaryEntry f = folderRow(0, 2021);
    importRows(java.util.Arrays.asList(f, dayRow(f.getId(), 1, 0, 2021)));
    DiaryEntry orphan = dayRow(UUID.randomUUID(), 1, 0, 2021);
    mDb.diaryEntryDao().insert(orphan); // e.g. left by an older version
    Result<Integer> folders = new Result<>();
    mRepo.countFolders(folders);
    assertEquals(Integer.valueOf(1), folders.get());
    Result<Integer> entries = new Result<>();
    mRepo.countEntries(entries);
    assertEquals(Integer.valueOf(2), entries.get());

    Result<Void> deleted = new Result<>();
    mRepo.deleteAll(deleted);
    deleted.get(); // checkpoint + VACUUM ran without error
    Result<Integer> after = new Result<>();
    mRepo.countEntries(after);
    assertEquals(Integer.valueOf(0), after.get());
  }

  private interface Call<T> {
    void run(DiaryRepository.ResultCallback<T> callback);
  }

  private static <T> T call(Call<T> call) throws Exception {
    Result<T> result = new Result<>();
    call.run(result);
    return result.get();
  }

  // --- 6.0: drafts, months, trash ---

  @Test
  public void draftsOfNewAndExistingEntries() throws Exception {
    DiaryEntry march = folderRow(2, 2026);
    DiaryEntry stored = dayRow(march.getId(), 5, 2, 2026);
    importRows(java.util.Arrays.asList(march, stored));
    mNow = 2_000_000L;
    EntryDraft first = EntryDraft.forNew(EntryDraft.newKey());
    first.text = "one";
    first.year = 2026;
    first.month = 2;
    first.day = 9;
    EntryDraft second = EntryDraft.forNew(EntryDraft.newKey());
    second.text = "two";
    EntryDraft empty = EntryDraft.forNew(EntryDraft.newKey());
    EntryDraft change = EntryDraft.forEntry(stored.getId(), march.getId());
    change.text = "changed";
    for (EntryDraft draft : new EntryDraft[]{first, second, empty, change}) {
      DiaryRepositoryTest.<Void>call(cb -> mRepo.saveDraft(draft, cb));
    }
    assertEquals(3, DiaryRepositoryTest.<List<EntryDraft>>call(mRepo::getOpenDrafts).size());
    assertEquals("changed", DiaryRepositoryTest.<EntryDraft>call(
        cb -> mRepo.getDraft(stored.getId(), null, cb)).text);

    // Write continues the unsaved entry of the day, then opens the day's entry, then a new one.
    WriteTarget target = DiaryRepositoryTest.call(cb -> mRepo.findWriteTarget(20260309, cb));
    assertEquals(first.key, target.draftKey);
    target = DiaryRepositoryTest.call(cb -> mRepo.findWriteTarget(20260305, cb));
    assertEquals(stored.getId(), target.entryId);
    target = DiaryRepositoryTest.call(cb -> mRepo.findWriteTarget(20260306, cb));
    assertNull(target.entryId);
    assertNull(target.draftKey);

    mRepo.clearDraft(null, first.key);
    mRepo.clearDraft(stored.getId(), null);
    assertEquals(1, DiaryRepositoryTest.<List<EntryDraft>>call(mRepo::getOpenDrafts).size());
  }

  @Test
  public void savingCreatesTheMonthOnceAndMovesOnlyWhenTheMonthChanges() throws Exception {
    DiaryEntryDAO dao = mDb.diaryEntryDao();
    DiaryEntry a = dayRow(null, 3, 6, 2026);
    DiaryEntry b = dayRow(null, 4, 6, 2026);
    DiaryRepositoryTest.<DiaryEntry>call(cb -> mRepo.saveNewEntry(a, "new/a", cb));
    DiaryRepositoryTest.<DiaryEntry>call(cb -> mRepo.saveNewEntry(b, "new/b", cb));
    assertEquals(1, dao.countFoldersNow(DiaryEntry.FOLDER_GROUP));
    UUID july = dao.getEntryNow(a.getId()).getGroup();

    a.setMonth(7);
    assertTrue(DiaryRepositoryTest.<Boolean>call(cb -> mRepo.saveChangedEntry(a, cb)));
    assertEquals(7, dao.getEntryNow(dao.getEntryNow(a.getId()).getGroup()).getMonth());

    // An entry that an old version filed under another month stays there.
    DiaryEntry stray = dayRow(july, 28, 1, 2026);
    dao.insert(stray);
    stray.setDay(27);
    assertTrue(DiaryRepositoryTest.<Boolean>call(cb -> mRepo.saveChangedEntry(stray, cb)));
    assertEquals(july, dao.getEntryNow(stray.getId()).getGroup());
  }

  @Test
  public void trashKeepsAnEntryAndRestoresItsMonth() throws Exception {
    DiaryEntryDAO dao = mDb.diaryEntryDao();
    DiaryEntry march = folderRow(2, 2026);
    DiaryEntry entry = dayRow(march.getId(), 5, 2, 2026);
    entry.setMood(4);
    entry.setTags("Family");
    entry.setCreatedAt(77);
    importRows(java.util.Arrays.asList(march, entry));

    DiaryRepositoryTest.<Integer>call(cb -> mRepo.deleteFolder(march.getId(), cb));
    assertEquals(0, dao.getAllEntriesNow().size());
    assertEquals(1, dao.countTrashNow());
    assertEquals(Integer.valueOf(1), DiaryRepositoryTest.<Integer>call(
        cb -> mRepo.restoreFromTrash(java.util.Collections.singletonList(entry.getId()), cb)));
    DiaryEntry back = dao.getEntryNow(entry.getId());
    assertEquals(Integer.valueOf(4), back.getMood());
    assertEquals("Family", back.getTags());
    assertEquals(77L, back.getCreatedAt());
    assertEquals(2, dao.getEntryNow(back.getGroup()).getMonth());
    assertEquals(0, dao.countTrashNow());
  }

  @Test
  public void trashIsKeptForThirtyDaysAndLeftByImports() throws Exception {
    DiaryEntryDAO dao = mDb.diaryEntryDao();
    DiaryEntry march = folderRow(2, 2026);
    DiaryEntry entry = dayRow(march.getId(), 5, 2, 2026);
    importRows(java.util.Arrays.asList(march, entry));
    DiaryRepositoryTest.<Boolean>call(cb -> mRepo.delete(entry, cb));
    importRows(java.util.Arrays.asList(march, entry));
    assertEquals(0, dao.countTrashNow());

    DiaryRepositoryTest.<Boolean>call(cb -> mRepo.delete(entry, cb));
    mNow += TrashedEntry.KEEP_MILLIS - 1;
    assertEquals(Integer.valueOf(0), DiaryRepositoryTest.<Integer>call(mRepo::purgeTrash));
    mNow += 1;
    assertEquals(Integer.valueOf(1), DiaryRepositoryTest.<Integer>call(mRepo::purgeTrash));
  }

  /** Deleting an entry and importing an older backup must not lose what was written since. */
  @Test
  public void importBringsATrashedEntryBackWithItsLatestText() throws Exception {
    DiaryEntryDAO dao = mDb.diaryEntryDao();
    DiaryEntry march = folderRow(2, 2026);
    DiaryEntry inBackup = dayRow(march.getId(), 5, 2, 2026);
    inBackup.setText("old");
    importRows(java.util.Arrays.asList(march, inBackup));
    DiaryEntry changed = dao.getEntryNow(inBackup.getId());
    changed.setText("written after the backup");
    changed.setTags("travel");
    DiaryRepositoryTest.<Boolean>call(cb -> mRepo.update(changed, cb));
    DiaryRepositoryTest.<Boolean>call(cb -> mRepo.delete(changed, cb));

    importRows(java.util.Arrays.asList(march, inBackup));

    DiaryEntry back = dao.getEntryNow(inBackup.getId());
    assertEquals("written after the backup", back.getText());
    assertEquals("travel", back.getTags());
    assertEquals(march.getId(), back.getGroup());
    assertEquals(0, dao.countTrashNow());
  }
}
