package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Backups made by every older format can still be read. The files in
 * {@code src/test/resources/old-backups} were written by the released versions (invented entries,
 * password "fixture-pass"): never regenerate or change them.
 */
public class OldBackupsTest {

  private static byte[] file(String name) throws IOException {
    try (InputStream in = OldBackupsTest.class.getResourceAsStream("/old-backups/" + name)) {
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      byte[] buffer = new byte[4096];
      for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
      return out.toByteArray();
    }
  }

  /** The same 2 months and 6 entries are in every file. */
  private static void check(List<DiaryEntry> rows, boolean hasMoods) {
    int folders = 0;
    boolean found = false;
    for (DiaryEntry row : rows) {
      assertEquals("", row.getTags());
      if (row.isFolder()) folders++;
      if ("Trip, \"day one\"".equals(row.getDesc())) {
        found = true;
        assertEquals(20260305, Days.number(row.getYear(), row.getMonth(), row.getDay()));
        assertTrue(row.getText().contains("café"));
        assertTrue(Tags.of(row).contains("work_2026"));
        assertEquals(hasMoods ? Integer.valueOf(5) : null, row.getMood());
        assertEquals(hasMoods, row.isFavorite());
        assertEquals(hasMoods, row.getCreatedAt() > 0);
      }
    }
    assertEquals(8, rows.size());
    assertEquals(2, folders);
    assertTrue(found);
  }

  @Test
  public void version1Text() throws Exception {
    check(BackupFiles.readPlain(file("v1-legacy.csv")), false);
  }

  @Test
  public void version2Csv() throws Exception {
    check(BackupFiles.readPlain(file("v2-v4-diary.csv")), false);
  }

  @Test
  public void version3And4Encrypted() throws Exception {
    check(BackupFiles.readEncrypted(file("v3-v4.ddbackup"), "fixture-pass".toCharArray()), false);
  }

  @Test
  public void version5Encrypted() throws Exception {
    check(BackupFiles.readEncrypted(file("v5.1.ddbackup"), "fixture-pass".toCharArray()), true);
  }
}
