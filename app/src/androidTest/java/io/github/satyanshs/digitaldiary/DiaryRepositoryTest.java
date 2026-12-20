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
      assertTrue("callback not called", latch.await(5, TimeUnit.SECONDS));
      assertTrue("callback not on the main thread", onMain);
      if (error.get() != null) throw error.get();
      return value.get();
    }

    Exception getError() throws Exception {
      assertTrue("callback not called", latch.await(5, TimeUnit.SECONDS));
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
  }

  @Test
  public void draftsSaveReadAndClear() throws Exception {
    UUID folder = UUID.randomUUID();
    EntryDraft draft = new EntryDraft(folder, null);
    draft.text = "unsaved";
    Result<Void> saved = new Result<>();
    mRepo.saveDraft(draft, saved);
    saved.get();

    Result<EntryDraft> read = new Result<>();
    mRepo.getDraft(folder, null, read);
    EntryDraft got = read.get();
    assertEquals("unsaved", got.text);
    assertEquals(1_000_000L, got.updatedAt);

    Result<Void> cleared = new Result<>();
    mRepo.clearDraft(folder, null, cleared);
    cleared.get();
    Result<EntryDraft> none = new Result<>();
    mRepo.getLatestDraft(none);
    assertNull(none.get());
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
}
