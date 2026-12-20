package io.github.satyanshs.digitaldiary;

import org.junit.Test;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static io.github.satyanshs.digitaldiary.DiaryEntry.FOLDER_GROUP;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Local unit tests for the backup file format in {@link DiaryBackup}. */
public class DiaryBackupTest {

    private static DiaryEntry entry(int day, int month, int year, UUID id, UUID group, String desc, String text) {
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

    private static String write(List<DiaryEntry> entries) throws IOException {
        StringWriter out = new StringWriter();
        DiaryBackup.write(entries, out);
        return out.toString();
    }

    private static List<DiaryEntry> read(String content) throws Exception {
        return DiaryBackup.read(new StringReader(content));
    }

    private static void assertEntryEquals(DiaryEntry expected, DiaryEntry actual) {
        assertEquals(expected.getDay(), actual.getDay());
        assertEquals(expected.getMonth(), actual.getMonth());
        assertEquals(expected.getYear(), actual.getYear());
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getGroup(), actual.getGroup());
        assertEquals(expected.getDesc(), actual.getDesc());
        assertEquals(expected.getText(), actual.getText());
    }

    /**
     * The folder sentinel is written into every backup file and every database row, so its value
     * must never change. This test fails if someone edits {@link DiaryEntry#FOLDER_GROUP}.
     */
    @Test
    public void folderGroupSentinel_neverChanges() {
        assertEquals(UUID.fromString("843e44ed-6e97-4930-858f-12ead8dea0bf"), FOLDER_GROUP);
    }

    private static void assertRejected(String content) throws Exception {
        try {
            read(content);
            fail("Expected BackupFormatException for: " + content);
        } catch (DiaryBackup.BackupFormatException expected) {
            // ok
        }
    }

    // ---- current CSV format ----

    @Test
    public void roundTrip_preservesTrickyText() throws Exception {
        UUID folderId = UUID.randomUUID();
        List<DiaryEntry> entries = Arrays.asList(
                entry(1, 11, 2022, folderId, FOLDER_GROUP, "", ""),
                entry(14, 11, 2022, UUID.randomUUID(), folderId,
                        "Title, with comma", "He said \"hi\", then left.\nSecond line\n\nThird==>>line\n"),
                entry(31, 11, 2022, UUID.randomUUID(), folderId,
                        "==>>", "\"\"quoted at both ends\"\""),
                entry(2, 0, 2023, UUID.randomUUID(), folderId,
                        "Back\\slash \\\" and ünïcödé", ",\n,\n"),
                entry(3, 0, 2023, UUID.randomUUID(), folderId, "", ""));

        String csv = write(entries);
        List<DiaryEntry> parsed = read(csv);

        assertEquals(entries.size(), parsed.size());
        for (int i = 0; i < entries.size(); i++) {
            assertEntryEquals(entries.get(i), parsed.get(i));
        }
    }

    @Test
    public void write_startsWithHeaderRow() throws Exception {
        String csv = write(Collections.singletonList(
                entry(5, 3, 2021, UUID.randomUUID(), FOLDER_GROUP, "d", "t")));
        assertTrue(csv, csv.startsWith("\"day\",\"month\",\"year\",\"id\",\"group\",\"desc\",\"text\"\n"));
    }

    @Test
    public void write_nullDescTextAndGroup_readBackAsEmptyAndNull() throws Exception {
        DiaryEntry e = entry(5, 3, 2021, UUID.randomUUID(), null, null, null);
        List<DiaryEntry> parsed = read(write(Collections.singletonList(e)));
        assertEquals(1, parsed.size());
        assertNull(parsed.get(0).getGroup());
        assertEquals("", parsed.get(0).getDesc());
        assertEquals("", parsed.get(0).getText());
    }

    @Test
    public void emptyDiary_roundTripsToEmptyList() throws Exception {
        assertTrue(read(write(new ArrayList<>())).isEmpty());
    }

    @Test
    public void read_acceptsUnquotedCrlfAndBom() throws Exception {
        UUID id = UUID.randomUUID();
        String csv = "﻿day,month,year,id,group,desc,text\r\n"
                + "7,6,2021," + id + "," + FOLDER_GROUP + ",plain,\"multi\r\nline\"\r\n";
        List<DiaryEntry> parsed = read(csv);
        assertEquals(1, parsed.size());
        // CRLF inside a quoted field is normalised to "\n" (see DiaryBackup class docs).
        assertEntryEquals(entry(7, 6, 2021, id, FOLDER_GROUP, "plain", "multi\nline"), parsed.get(0));
    }

    // ---- legacy ==>> format ----

    /** Builds a file exactly as the pre-v2.0 exporter did: each field followed by "==>>", no newlines added. */
    private static String legacy(DiaryEntry... entries) {
        StringBuilder sb = new StringBuilder();
        for (DiaryEntry e : entries) {
            sb.append(e.getDay()).append("==>>");
            sb.append(e.getMonth()).append("==>>");
            sb.append(e.getYear()).append("==>>");
            sb.append(e.getId()).append("==>>");
            sb.append(e.getGroup()).append("==>>");
            sb.append(e.getDesc()).append("==>>");
            sb.append(e.getText()).append("==>>");
        }
        return sb.toString();
    }

    @Test
    public void read_legacyFormat() throws Exception {
        UUID folderId = UUID.fromString("0b6f1c2e-6a4d-4c55-9a0e-3f0e5d2b9a11");
        DiaryEntry folder = entry(1, 6, 2022, folderId, FOLDER_GROUP, "", "");
        DiaryEntry day = entry(15, 6, 2022, UUID.fromString("c3a1d2e4-7b8f-4a9b-8c0d-1e2f3a4b5c6d"),
                folderId, "Beach trip", "Went to the beach, it was \"great\".\nSwam all day.");
        String content = legacy(folder, day);

        List<DiaryEntry> parsed = read(content);

        assertEquals(2, parsed.size());
        assertEntryEquals(folder, parsed.get(0));
        assertEntryEquals(day, parsed.get(1));
    }

    @Test
    public void read_legacyFormat_withTrailingNewline() throws Exception {
        DiaryEntry folder = entry(1, 0, 2021, UUID.randomUUID(), FOLDER_GROUP, "", "");
        List<DiaryEntry> parsed = read(legacy(folder) + "\n");
        assertEquals(1, parsed.size());
        assertEntryEquals(folder, parsed.get(0));
    }

    @Test
    public void read_emptyLegacyFile_isEmptyList() throws Exception {
        assertTrue(read("").isEmpty());
    }

    // ---- malformed input ----

    @Test
    public void read_rejectsLegacyWithWrongFieldCount() throws Exception {
        // A desc containing "==>>" adds a field, shifting everything after it.
        DiaryEntry e = entry(1, 0, 2021, UUID.randomUUID(), FOLDER_GROUP, "a==>>b", "t");
        assertRejected(legacy(e));
    }

    @Test
    public void read_rejectsLegacyWithBadNumbers() throws Exception {
        assertRejected("x==>>0==>>2021==>>" + UUID.randomUUID() + "==>>" + FOLDER_GROUP + "==>>d==>>t==>>");
    }

    @Test
    public void read_rejectsRandomText() throws Exception {
        assertRejected("this is not a backup");
    }

    @Test
    public void read_rejectsWrongHeader() throws Exception {
        assertRejected("day,month,year,id,group,desc\n1,0,2021," + UUID.randomUUID() + "," + FOLDER_GROUP + ",d\n");
    }

    @Test
    public void read_rejectsRowWithMissingField() throws Exception {
        assertRejected("day,month,year,id,group,desc,text\n1,0,2021," + UUID.randomUUID() + "," + FOLDER_GROUP + ",d\n");
    }

    @Test
    public void read_rejectsBadUuid() throws Exception {
        assertRejected("day,month,year,id,group,desc,text\n1,0,2021,not-a-uuid," + FOLDER_GROUP + ",d,t\n");
    }

    @Test
    public void read_rejectsOutOfRangeMonth() throws Exception {
        assertRejected("day,month,year,id,group,desc,text\n1,12,2021," + UUID.randomUUID() + "," + FOLDER_GROUP + ",d,t\n");
    }

    @Test
    public void read_rejectsUnterminatedQuote() throws Exception {
        assertRejected("day,month,year,id,group,desc,text\n1,0,2021," + UUID.randomUUID() + "," + FOLDER_GROUP + ",\"d,t\n");
    }

    @Test
    public void read_rejectsWholeFileIfOneRowIsBad() throws Exception {
        String good = "1,0,2021," + UUID.randomUUID() + "," + FOLDER_GROUP + ",d,t\n";
        assertRejected("day,month,year,id,group,desc,text\n" + good + good.replace("2021", "abcd"));
    }
}
