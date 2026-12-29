package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** JVM tests for {@link OwnBackups}: which files the automatic backup writes and deletes. */
public class OwnBackupsTest {

  private static final int FAST = 1_000;
  private static final char[] PASSWORD = "backup password 1".toCharArray();
  private static final long DAY = 24L * 60 * 60 * 1000;
  private static final long START = 1_796_000_000_000L;
  private static final String MANUAL = "DigitalDiary-2026-12-20.ddbackup";

  /** A folder in memory, which can fail in the ways a real one does. */
  private static final class FakeFolder implements BackupFolder {
    final Map<String, String> names = new LinkedHashMap<>();
    final Map<String, byte[]> contents = new LinkedHashMap<>();
    boolean failOnWrite;
    boolean damageOnWrite;
    boolean cannotDelete;
    private int mNextId;

    String add(String name, byte[] content) {
      String id = "folder:" + name + "/" + mNextId++;
      names.put(id, name);
      contents.put(id, content);
      return id;
    }

    String idOf(String name) {
      for (Map.Entry<String, String> e : names.entrySet()) {
        if (e.getValue().equals(name)) return e.getKey();
      }
      throw new AssertionError("No file " + name);
    }

    List<String> list() {
      return new ArrayList<>(names.values());
    }

    @Override
    public Document create(String name) {
      return new Document(add(name, new byte[0]), name, 0);
    }

    @Override
    public Document find(String id) {
      return names.containsKey(id)
          ? new Document(id, names.get(id), contents.get(id).length) : null;
    }

    @Override
    public BackupTarget file(String id) {
      return new BackupTarget() {
        @Override
        public OutputStream openOutput() throws IOException {
          if (failOnWrite) throw new IOException("No space");
          return new ByteArrayOutputStream() {
            @Override
            public void close() {
              byte[] written = toByteArray();
              if (damageOnWrite) written[written.length - 1] ^= 1;
              contents.put(id, written);
            }
          };
        }

        @Override
        public InputStream openInput() {
          return new ByteArrayInputStream(contents.get(id));
        }

        @Override
        public void delete() {
          if (cannotDelete) return;
          names.remove(id);
          contents.remove(id);
        }
      };
    }
  }

  /**
   * Reads like SharedPreferences after a restart of the app: Android's XML has spaces after a text
   * that ends with a line break, and they come back as part of the text.
   */
  private static final class FakeStore implements OwnBackups.Store {
    String files;

    @Override
    public String read() {
      return files != null && files.endsWith("\n") ? files + "    " : files;
    }

    @Override
    public void write(String newFiles) {
      files = newFiles;
    }
  }

  private final FakeFolder mFolder = new FakeFolder();
  private final FakeStore mStore = new FakeStore();

  private static List<DiaryEntry> diary() {
    DiaryEntry entry = new DiaryEntry();
    entry.setDay(3);
    entry.setMonth(11);
    entry.setYear(2026);
    entry.setId(UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"));
    entry.setGroup(UUID.fromString("11111111-2222-3333-4444-555555555555"));
    entry.setDesc("Title");
    entry.setText("नमस्ते 😀");
    return Collections.singletonList(entry);
  }

  /** One run as {@link AutoBackup} does it, with a new object as after a new start of the app. */
  private String backUp(long now) throws Exception {
    Date date = new Date(now);
    OwnBackups backups = new OwnBackups(mStore);
    backups.write(mFolder, diary(), PASSWORD, date, FAST);
    backups.deleteOld(mFolder);
    return OwnBackups.fileName(date);
  }

  private void assertFails(long now) {
    try {
      backUp(now);
      fail("no exception");
    } catch (Exception expected) {
      // as it should be
    }
  }

  @Test
  public void names_areUnlikeThoseOfAnExport() {
    String name = OwnBackups.fileName(new Date(START));
    assertTrue(name, OwnBackups.isOwnName(name));
    for (String other : Arrays.asList(MANUAL, "DigitalDiary-auto-2026-12-20.ddbackup",
        name + ".txt", "x" + name, name.replace("auto", "Auto"),
        name.replace(".ddbackup", " (1).ddbackup"), name.replace(".ddbackup", "xddbackup"), "")) {
      assertFalse(other, OwnBackups.isOwnName(other));
    }
  }

  @Test
  public void writesAFileThatOpensLikeAnExport() throws Exception {
    String name = backUp(START);
    assertEquals(Collections.singletonList(name), mFolder.list());
    List<DiaryEntry> read =
        BackupFiles.readEncrypted(mFolder.contents.get(mFolder.idOf(name)), PASSWORD);
    assertEquals(1, read.size());
    assertEquals("नमस्ते 😀", read.get(0).getText());
    assertEquals(1, new OwnBackups(mStore).count());
  }

  @Test
  public void keepsTheNewestFive() throws Exception {
    List<String> names = new ArrayList<>();
    for (int i = 0; i < 8; i++) names.add(backUp(START + i * DAY));
    assertEquals(names.subList(3, 8), mFolder.list());
    assertEquals(OwnBackups.KEEP, new OwnBackups(mStore).count());
  }

  @Test
  public void clockSetBack_deletesTheOldestWritten_notTheLowestDate() throws Exception {
    List<String> names = new ArrayList<>();
    for (int i = 0; i < 5; i++) names.add(backUp(START + i * DAY));
    String newest = backUp(START - 100 * DAY);
    assertFalse(mFolder.list().contains(names.get(0)));
    assertTrue(mFolder.list().contains(newest));
  }

  @Test
  public void neverDeletesOtherFiles() throws Exception {
    // The second has the name of an automatic backup, but this app hasn't made it.
    String foreign = OwnBackups.fileName(new Date(START - 50 * DAY));
    mFolder.add(MANUAL, new byte[] {1});
    mFolder.add(foreign, new byte[] {2});
    mFolder.add("notes.txt", new byte[] {3});
    for (int i = 0; i < 9; i++) backUp(START + i * DAY);
    assertTrue(mFolder.list().containsAll(Arrays.asList(MANUAL, foreign, "notes.txt")));
    assertEquals(3 + OwnBackups.KEEP, mFolder.list().size());
  }

  @Test
  public void keepsOwnFilesThatTheUserRenamedOrChanged() throws Exception {
    String renamed = mFolder.idOf(backUp(START));
    String changed = mFolder.idOf(backUp(START + DAY));
    mFolder.names.put(renamed, "Before the move.ddbackup");
    mFolder.contents.put(changed, new byte[] {1, 2, 3});
    for (int i = 2; i < 10; i++) backUp(START + i * DAY);
    assertNotNull(mFolder.find(renamed));
    assertNotNull(mFolder.find(changed));
    assertEquals(2 + OwnBackups.KEEP, mFolder.list().size());
  }

  @Test
  public void failedWrite_deletesNothingOld_andLeavesNoHalfFile() throws Exception {
    for (int i = 0; i < 5; i++) backUp(START + i * DAY);
    List<String> before = mFolder.list();
    mFolder.failOnWrite = true;
    for (int i = 5; i < 9; i++) assertFails(START + i * DAY);
    assertEquals(before, mFolder.list());
    assertEquals(5, new OwnBackups(mStore).count());
    mFolder.failOnWrite = false;
    backUp(START + 9 * DAY);
    assertEquals(before.subList(1, 5), mFolder.list().subList(0, 4));
    assertEquals(5, mFolder.list().size());
  }

  @Test
  public void damagedFile_failsTheCheck_andDeletesNothingOld() throws Exception {
    for (int i = 0; i < 5; i++) backUp(START + i * DAY);
    List<String> before = mFolder.list();
    mFolder.damageOnWrite = true;
    try {
      backUp(START + 5 * DAY);
      fail("no exception");
    } catch (BackupException e) {
      assertEquals(BackupException.Reason.VERIFY_FAILED, e.getReason());
    }
    assertEquals(before, mFolder.list());
  }

  @Test
  public void fileFromAnInterruptedRun_isDeletedByTheNextOne_andNotCounted() throws Exception {
    String good = backUp(START);
    mFolder.damageOnWrite = true;
    mFolder.cannotDelete = true; // as if the app had been closed before it could clean up
    assertFails(START + DAY);
    assertEquals(2, mFolder.list().size());
    assertEquals(1, new OwnBackups(mStore).count());
    mFolder.damageOnWrite = false;
    mFolder.cannotDelete = false;
    String next = backUp(START + 2 * DAY);
    assertEquals(Arrays.asList(good, next), mFolder.list());
  }

  @Test
  public void withoutItsList_deletesNothing() throws Exception {
    for (int i = 0; i < 5; i++) backUp(START + i * DAY);
    mStore.files = mStore.files.replace(" true", ""); // damaged
    for (int i = 5; i < 8; i++) backUp(START + i * DAY);
    assertEquals(8, mFolder.list().size());
  }
}
