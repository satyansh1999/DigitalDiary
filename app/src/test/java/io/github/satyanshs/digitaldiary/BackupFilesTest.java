package io.github.satyanshs.digitaldiary;

import static io.github.satyanshs.digitaldiary.DiaryEntry.FOLDER_GROUP;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

/** JVM tests for {@link BackupFiles}: encrypted round trips, older plain formats, size caps. */
public class BackupFilesTest {

  private static final int FAST = 1_000;
  private static final char[] PASSWORD = "backup password 1".toCharArray();

  private static final UUID FOLDER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
  private static final UUID ENTRY_ID = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

  private static DiaryEntry entry(int day, int month, int year, UUID id, UUID group, String desc,
                                  String text) {
    DiaryEntry e = new DiaryEntry();
    e.setDay(day);
    e.setMonth(month);
    e.setYear(year);
    e.setId(id);
    e.setGroup(group);
    e.setDesc(desc);
    e.setText(text);
    return e;
  }

  private static void assertEntryEquals(DiaryEntry expected, DiaryEntry actual) {
    assertEquals(expected.getDay(), actual.getDay());
    assertEquals(expected.getMonth(), actual.getMonth());
    assertEquals(expected.getYear(), actual.getYear());
    assertEquals(expected.getId(), actual.getId());
    assertEquals(expected.getGroup(), actual.getGroup());
    assertEquals(expected.getDesc(), actual.getDesc());
    assertEquals(expected.getText(), actual.getText());
    assertEquals(expected.getCreatedAt(), actual.getCreatedAt());
    assertEquals(expected.getUpdatedAt(), actual.getUpdatedAt());
    assertEquals(expected.isFavorite(), actual.isFavorite());
    assertEquals(expected.getMood(), actual.getMood());
  }

  private static BackupException.Reason reason(ThrowingRunnable r) {
    try {
      r.run();
      fail("no exception");
      return null;
    } catch (BackupException e) {
      return e.getReason();
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private interface ThrowingRunnable {
    void run() throws Exception;
  }

  @Test
  public void encrypted_roundTripWithTrickyText() throws Exception {
    List<DiaryEntry> entries = Arrays.asList(
        entry(1, 0, 2021, FOLDER_ID, FOLDER_GROUP, "", ""),
        entry(14, 1, 2021, ENTRY_ID, FOLDER_ID, "Title, with \"quotes\"",
            "Line 1\nLine 2 ==>> not a delimiter\né́ 😀 ‮right-to-left‬, done"),
        entry(31, 11, 9999, UUID.randomUUID(), FOLDER_ID, "", "﻿ starts with a BOM"));
    byte[] file = BackupFiles.createEncrypted(entries, PASSWORD, FAST).file;
    assertTrue(BackupFiles.isEncrypted(file));
    // The plain text must not be visible in the file.
    String raw = new String(file, StandardCharsets.ISO_8859_1);
    assertFalse(raw.contains("Title"));
    assertFalse(raw.contains("day,month"));

    List<DiaryEntry> back = BackupFiles.readEncrypted(file, PASSWORD);
    assertEquals(entries.size(), back.size());
    for (int i = 0; i < entries.size(); i++) assertEntryEquals(entries.get(i), back.get(i));
  }

  @Test
  public void encrypted_roundTripKeepsV2Columns() throws Exception {
    DiaryEntry e = entry(14, 1, 2021, ENTRY_ID, FOLDER_ID, "t", "x");
    e.setCreatedAt(1734690000000L);
    e.setUpdatedAt(1734690000001L);
    e.setFavorite(true);
    e.setMood(2);
    List<DiaryEntry> entries = Arrays.asList(entry(1, 1, 2021, FOLDER_ID, FOLDER_GROUP, "", ""), e);
    byte[] file = BackupFiles.createEncrypted(entries, PASSWORD, FAST).file;
    List<DiaryEntry> back = BackupFiles.readEncrypted(file, PASSWORD);
    assertEquals(2, back.size());
    for (int i = 0; i < entries.size(); i++) assertEntryEquals(entries.get(i), back.get(i));
  }

  @Test
  public void encrypted_emptyDiary() throws Exception {
    byte[] file = BackupFiles.createEncrypted(Arrays.asList(), PASSWORD, FAST).file;
    assertEquals(0, BackupFiles.readEncrypted(file, PASSWORD).size());
  }

  @Test
  public void encrypted_verifyWithKeys() throws Exception {
    BackupCrypto.Sealed sealed = BackupFiles.createEncrypted(
        Arrays.asList(entry(2, 3, 2020, ENTRY_ID, FOLDER_ID, "d", "t")), PASSWORD, FAST);
    assertEquals(1, BackupFiles.readEncrypted(sealed.file, sealed.keys).size());
  }

  @Test
  public void encrypted_wrongPassword() throws Exception {
    byte[] file = BackupFiles.createEncrypted(Arrays.asList(), PASSWORD, FAST).file;
    assertEquals(BackupException.Reason.WRONG_PASSWORD,
        reason(() -> BackupFiles.readEncrypted(file, "nope nope".toCharArray())));
  }

  @Test
  public void encrypted_authenticatedButNotCsv_isDamaged() throws Exception {
    byte[] gz = gzip("this is not a backup".getBytes(StandardCharsets.UTF_8));
    byte[] file = BackupCrypto.seal(gz, PASSWORD, FAST).file;
    assertEquals(BackupException.Reason.DAMAGED, reason(() -> BackupFiles.readEncrypted(file, PASSWORD)));
  }

  @Test
  public void plainV2Csv_withAndWithoutBom() throws Exception {
    String csv = "\"day\",\"month\",\"year\",\"id\",\"group\",\"desc\",\"text\"\n"
        + "\"1\",\"0\",\"2021\",\"" + FOLDER_ID + "\",\"" + FOLDER_GROUP + "\",\"\",\"\"\n"
        + "\"14\",\"0\",\"2021\",\"" + ENTRY_ID + "\",\"" + FOLDER_ID + "\",\"Title\",\"Body, with \"\"quotes\"\"\n"
        + "and newlines\"\n";
    byte[] plain = csv.getBytes(StandardCharsets.UTF_8);
    assertFalse(BackupFiles.isEncrypted(plain));
    List<DiaryEntry> entries = BackupFiles.readPlain(plain);
    assertEquals(2, entries.size());
    assertEquals("Body, with \"quotes\"\nand newlines", entries.get(1).getText());

    byte[] bom = new byte[plain.length + 3];
    bom[0] = (byte) 0xEF;
    bom[1] = (byte) 0xBB;
    bom[2] = (byte) 0xBF;
    System.arraycopy(plain, 0, bom, 3, plain.length);
    assertEquals(2, BackupFiles.readPlain(bom).size());
  }

  @Test
  public void plainV1Legacy() throws Exception {
    String legacy = "1==>>0==>>2021==>>" + FOLDER_ID + "==>>" + FOLDER_GROUP + "==>>==>>==>>"
        + "14==>>0==>>2021==>>" + ENTRY_ID + "==>>" + FOLDER_ID + "==>>Title==>>Text, here==>>";
    List<DiaryEntry> entries = BackupFiles.readPlain(legacy.getBytes(StandardCharsets.UTF_8));
    assertEquals(2, entries.size());
    assertEquals("Text, here", entries.get(1).getText());
  }

  @Test
  public void plain_invalidUtf8_isRejected() {
    byte[] header = "day,month,year,id,group,desc,text\n1,0,2021,".getBytes(StandardCharsets.US_ASCII);
    byte[] bad = Arrays.copyOf(header, header.length + 2);
    bad[header.length] = (byte) 0xC3; // truncated 2-byte sequence
    bad[header.length + 1] = (byte) 0x28;
    assertEquals(BackupException.Reason.NOT_A_BACKUP, reason(() -> BackupFiles.readPlain(bad)));
  }

  @Test
  public void plain_otherFiles_areNotBackups() {
    assertEquals(BackupException.Reason.NOT_A_BACKUP, reason(() -> BackupFiles.readPlain(new byte[0])));
    assertEquals(BackupException.Reason.NOT_A_BACKUP,
        reason(() -> BackupFiles.readPlain("Shopping list: milk, eggs".getBytes(StandardCharsets.UTF_8))));
    assertEquals(BackupException.Reason.NOT_A_BACKUP,
        reason(() -> BackupFiles.readPlain(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0, 0})));
    assertEquals(BackupException.Reason.NOT_A_BACKUP,
        reason(() -> BackupFiles.readPlain("day,month,year\n1,2,3\n".getBytes(StandardCharsets.UTF_8))));
  }

  @Test
  public void readAll_capsTheFileSize() throws Exception {
    byte[] data = new byte[1000];
    assertArrayEquals(data, BackupFiles.readAll(new ByteArrayInputStream(data), 1000));
    assertEquals(BackupException.Reason.TOO_LARGE,
        reason(() -> BackupFiles.readAll(new ByteArrayInputStream(data), 999)));
  }

  @Test
  public void gzipBomb_isCapped() throws Exception {
    // 10 MB of zeros compresses to ~10 KB.
    byte[] bomb = gzip(new byte[10 * 1024 * 1024]);
    assertTrue(bomb.length < 100_000);
    assertEquals(BackupException.Reason.TOO_LARGE, reason(() -> BackupFiles.gunzip(bomb, 1024 * 1024)));
    byte[] file = BackupCrypto.seal(bomb, PASSWORD, FAST).file;
    assertEquals(BackupException.Reason.TOO_LARGE,
        reason(() -> BackupFiles.parseOpened(BackupCrypto.open(file, PASSWORD), 1024 * 1024)));
  }

  @Test
  public void gunzip_garbage_isDamaged() {
    assertEquals(BackupException.Reason.DAMAGED,
        reason(() -> BackupFiles.gunzip(new byte[]{1, 2, 3, 4}, 1000)));
  }

  private static byte[] gzip(byte[] data) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
      gz.write(data);
    }
    return out.toByteArray();
  }
}
