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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
        assertEquals(expected.getCreatedAt(), actual.getCreatedAt());
        assertEquals(expected.getUpdatedAt(), actual.getUpdatedAt());
        assertEquals(expected.isFavorite(), actual.isFavorite());
        assertEquals(expected.getMood(), actual.getMood());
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
        assertTrue(csv, csv.startsWith("\"day\",\"month\",\"year\",\"id\",\"group\",\"desc\",\"text\","
                + "\"created_at\",\"updated_at\",\"favorite\",\"mood\",\"tags\"\n"));
    }

    // ---- header v2 columns ----

    @Test
    public void roundTrip_preservesV2Columns() throws Exception {
        UUID folderId = UUID.randomUUID();
        DiaryEntry folder = entry(1, 4, 2024, folderId, FOLDER_GROUP, "", "");
        DiaryEntry starred = entry(9, 4, 2024, UUID.randomUUID(), folderId, "t", "x");
        starred.setCreatedAt(1734690000000L);
        starred.setUpdatedAt(1734690100000L);
        starred.setFavorite(true);
        starred.setMood(5);
        DiaryEntry plain = entry(10, 4, 2024, UUID.randomUUID(), folderId, "u", "y");
        plain.setCreatedAt(7);
        plain.setMood(1);
        List<DiaryEntry> entries = Arrays.asList(folder, starred, plain);

        String csv = write(entries);
        assertTrue(csv, csv.contains("\"1734690000000\",\"1734690100000\",\"1\",\"5\",\"\"\n"));
        assertTrue(csv, csv.contains("\"0\",\"0\",\"0\",\"\",\"\"\n"));
        List<DiaryEntry> parsed = read(csv);

        assertEquals(entries.size(), parsed.size());
        for (int i = 0; i < entries.size(); i++) {
            assertEntryEquals(entries.get(i), parsed.get(i));
        }
    }

    @Test
    public void read_headerV1_appliesDefaults() throws Exception {
        UUID id = UUID.randomUUID();
        String csv = "\"day\",\"month\",\"year\",\"id\",\"group\",\"desc\",\"text\"\n"
                + "\"7\",\"6\",\"2021\",\"" + id + "\",\"" + FOLDER_GROUP + "\",\"d\",\"t\"\n";
        List<DiaryEntry> parsed = read(csv);
        assertEquals(1, parsed.size());
        DiaryEntry e = parsed.get(0);
        assertEntryEquals(entry(7, 6, 2021, id, FOLDER_GROUP, "d", "t"), e);
        assertEquals(0L, e.getCreatedAt());
        assertEquals(0L, e.getUpdatedAt());
        assertFalse(e.isFavorite());
        assertNull(e.getMood());
    }

    private static final String V2_HEADER =
            "day,month,year,id,group,desc,text,created_at,updated_at,favorite,mood\n";

    private static String v2Row(String createdAt, String favorite, String mood) {
        return "1,0,2021," + UUID.randomUUID() + "," + FOLDER_GROUP + ",d,t," + createdAt + ",0,"
                + favorite + "," + mood + "\n";
    }

    @Test
    public void read_headerV2_acceptsValidValues() throws Exception {
        List<DiaryEntry> parsed = read(V2_HEADER + v2Row("5", "1", "3") + v2Row("0", "0", ""));
        assertEquals(2, parsed.size());
        assertEquals(5L, parsed.get(0).getCreatedAt());
        assertTrue(parsed.get(0).isFavorite());
        assertEquals(Integer.valueOf(3), parsed.get(0).getMood());
        assertNull(parsed.get(1).getMood());
    }

    @Test
    public void read_headerV2_rejectsBadValues() throws Exception {
        assertRejected(V2_HEADER + v2Row("5", "2", ""));
        assertRejected(V2_HEADER + v2Row("5", "1", "0"));
        assertRejected(V2_HEADER + v2Row("5", "1", "6"));
        assertRejected(V2_HEADER + v2Row("-1", "1", ""));
        assertRejected(V2_HEADER + v2Row("soon", "1", ""));
    }

    @Test
    public void read_headerV2_rejectsV1LengthRows() throws Exception {
        assertRejected(V2_HEADER + "1,0,2021," + UUID.randomUUID() + "," + FOLDER_GROUP + ",d,t\n");
    }

    @Test
    public void write_nullDescTextAndGroup_readBackAsEmptyAndRepairedGroup() throws Exception {
        DiaryEntry e = entry(5, 3, 2021, UUID.randomUUID(), null, null, null);
        List<DiaryEntry> parsed = read(write(Collections.singletonList(e)));
        assertEquals(1, parsed.size());
        // B4: an empty group never comes back as null; it becomes an unused folder id, so the
        // import files the entry under its own month (ImportPlanner).
        assertNotNull(parsed.get(0).getGroup());
        assertFalse(parsed.get(0).isFolder());
        assertEquals("", parsed.get(0).getDesc());
        assertEquals("", parsed.get(0).getText());
    }

    @Test
    public void read_emptyGroups_getDistinctFolderIds() throws Exception {
        String csv = "day,month,year,id,group,desc,text\n"
                + "1,0,2021," + UUID.randomUUID() + ",,a,b\n"
                + "2,0,2021," + UUID.randomUUID() + ", ,c,d\n";
        List<DiaryEntry> parsed = read(csv);
        assertNotNull(parsed.get(0).getGroup());
        assertNotNull(parsed.get(1).getGroup());
        assertFalse(parsed.get(0).getGroup().equals(parsed.get(1).getGroup()));
    }

    // ---- CSV edge cases (own RFC 4180 reader/writer, v5.0) ----

    @Test
    public void write_quotesEveryFieldAndDoublesQuotes() throws Exception {
        DiaryEntry e = entry(2, 1, 2022, UUID.fromString("00000000-0000-0000-0000-000000000001"),
                FOLDER_GROUP, "a \"b\", c", "");
        String csv = write(Collections.singletonList(e));
        String row = csv.substring(csv.indexOf('\n') + 1);
        assertEquals("\"2\",\"1\",\"2022\",\"00000000-0000-0000-0000-000000000001\",\""
                + FOLDER_GROUP + "\",\"a \"\"b\"\", c\",\"\",\"0\",\"0\",\"0\",\"\",\"\"\n", row);
    }

    @Test
    public void parseCsv_edgeCases() throws Exception {
        assertTrue(DiaryBackup.parseCsv("").isEmpty());
        // Trailing line end does not add a record; missing one is fine too.
        assertEquals(1, DiaryBackup.parseCsv("a,b\n").size());
        assertEquals(1, DiaryBackup.parseCsv("a,b").size());
        // Empty fields, including a trailing one.
        assertEquals(Arrays.asList("", "x", ""), Arrays.asList(DiaryBackup.parseCsv(",x,\n").get(0)));
        // A field that is just a quote, and an empty quoted field.
        assertEquals(Arrays.asList("\"", ""), Arrays.asList(DiaryBackup.parseCsv("\"\"\"\",\"\"").get(0)));
        // Line ends inside quotes become \n; outside they end the record (\n, \r\n or \r).
        List<String[]> r = DiaryBackup.parseCsv("\"a\r\nb\rc\nd\"\r1\r\n2\n");
        assertEquals(3, r.size());
        assertEquals("a\nb\nc\nd", r.get(0)[0]);
        assertEquals("1", r.get(1)[0]);
        assertEquals("2", r.get(2)[0]);
        // A blank line is one empty field (skipped by read()).
        assertEquals(Arrays.asList(""), Arrays.asList(DiaryBackup.parseCsv("x\n\ny\n").get(1)));
        // Commas inside quotes stay in the field.
        assertEquals(Arrays.asList("a,b", "c"), Arrays.asList(DiaryBackup.parseCsv("\"a,b\",c").get(0)));
    }

    @Test
    public void parseCsv_rejectsTextAfterClosingQuote() throws Exception {
        try {
            DiaryBackup.parseCsv("\"a\"b,c\n");
            fail();
        } catch (DiaryBackup.BackupFormatException expected) {
            // ok
        }
    }

    @Test
    public void roundTrip_manyTrickyFields() throws Exception {
        String[] samples = {"", "\"", "\"\"", ",", "\n", "\n\n", " lead", "trail ", "a,\"b\"\nc",
                "==>>", "\uFEFFbom", "\u00e9\u0301 \uD83D\uDE00", "\\back\\slash\\", "'single'"};
        List<DiaryEntry> rows = new ArrayList<>();
        for (String desc : samples) {
            for (String text : samples) {
                rows.add(entry(1, 0, 2021, UUID.randomUUID(), UUID.randomUUID(), desc, text));
            }
        }
        List<DiaryEntry> back = read(write(rows));
        assertEquals(rows.size(), back.size());
        for (int i = 0; i < rows.size(); i++) assertEntryEquals(rows.get(i), back.get(i));
    }

    // ---- import rules (B5, B7) ----

    private static BackupException.Reason importReason(DiaryEntry row) {
        try {
            DiaryBackup.checkImportable(Collections.singletonList(row));
            return null;
        } catch (BackupException e) {
            return e.getReason();
        }
    }

    private static DiaryEntry dayEntry(int day, int month, int year) {
        return entry(day, month, year, UUID.randomUUID(), UUID.randomUUID(), "t", "x");
    }

    private static String repeat(char c, int n) {
        char[] a = new char[n];
        Arrays.fill(a, c);
        return new String(a);
    }

    @Test
    public void checkImportable_lengthLimits() {
        DiaryEntry e = dayEntry(1, 0, 2021);
        e.setDesc(repeat('t', DiaryEntry.MAX_TITLE_LENGTH));
        e.setText(repeat('x', DiaryEntry.MAX_TEXT_LENGTH));
        assertNull(importReason(e));

        e.setDesc(repeat('t', DiaryEntry.MAX_TITLE_LENGTH + 1));
        assertEquals(BackupException.Reason.ENTRY_TOO_LONG, importReason(e));

        e.setDesc("t");
        e.setText(repeat('x', DiaryEntry.MAX_TEXT_LENGTH + 1));
        assertEquals(BackupException.Reason.ENTRY_TOO_LONG, importReason(e));
    }

    @Test
    public void checkImportable_detailIsTheDateNotTheText() {
        DiaryEntry e = dayEntry(14, 2, 2021);
        e.setText("secret " + repeat('x', DiaryEntry.MAX_TEXT_LENGTH));
        try {
            DiaryBackup.checkImportable(Collections.singletonList(e));
            fail();
        } catch (BackupException ex) {
            assertEquals("2021-03-14", ex.getDetail());
            assertFalse(ex.getMessage().contains("secret"));
        }
    }

    @Test
    public void checkImportable_rejectsImpossibleDates() {
        assertEquals(BackupException.Reason.INVALID_DATE, importReason(dayEntry(31, 1, 2021))); // 31 Feb
        assertEquals(BackupException.Reason.INVALID_DATE, importReason(dayEntry(30, 1, 2024))); // 30 Feb, leap
        assertEquals(BackupException.Reason.INVALID_DATE, importReason(dayEntry(29, 1, 2023))); // 29 Feb, non-leap
        assertEquals(BackupException.Reason.INVALID_DATE, importReason(dayEntry(29, 1, 1900))); // century, non-leap
        assertEquals(BackupException.Reason.INVALID_DATE, importReason(dayEntry(31, 3, 2021))); // 31 Apr
        assertNull(importReason(dayEntry(29, 1, 2024))); // leap year
        assertNull(importReason(dayEntry(29, 1, 2000))); // 400-year leap year
        assertNull(importReason(dayEntry(28, 1, 2023)));
        assertNull(importReason(dayEntry(31, 11, 2021)));
        assertNull(importReason(dayEntry(30, 3, 2021)));
    }

    @Test
    public void checkImportable_folderDayIsNotChecked() {
        DiaryEntry folder = entry(31, 1, 2021, UUID.randomUUID(), FOLDER_GROUP, "", "");
        assertNull(importReason(folder));
    }

    @Test
    public void checkImportable_rejectsTheWholeListOnOneBadRow() {
        List<DiaryEntry> rows = Arrays.asList(dayEntry(1, 0, 2021), dayEntry(31, 1, 2021));
        try {
            DiaryBackup.checkImportable(rows);
            fail();
        } catch (BackupException e) {
            assertEquals("2021-02-31", e.getDetail());
        }
    }

    @Test
    public void read_acceptsImpossibleDatesSoExportsCanBeVerified() throws Exception {
        // Format check only; the import rules are applied separately (checkImportable).
        String csv = "day,month,year,id,group,desc,text\n31,1,2021," + UUID.randomUUID() + ","
                + UUID.randomUUID() + ",d,t\n";
        assertEquals(1, read(csv).size());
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

    // --- v3 header (6.0): tags ---

    @Test
    public void tagsSurviveABackup() throws Exception {
        UUID folderId = UUID.randomUUID();
        DiaryEntry entry = entry(14, 5, 2026, UUID.randomUUID(), folderId, "Title", "text #inline");
        entry.setTags("Family\nsummer \"trip\", 2026");
        StringWriter out = new StringWriter();
        DiaryBackup.write(Arrays.asList(
                entry(1, 5, 2026, folderId, FOLDER_GROUP, "", ""), entry), out);
        assertTrue(out.toString().startsWith("\"day\",\"month\",\"year\",\"id\",\"group\",\"desc\","
                + "\"text\",\"created_at\",\"updated_at\",\"favorite\",\"mood\",\"tags\"\n"));
        List<DiaryEntry> parsed = read(out.toString());
        assertEquals("Family\nsummer \"trip\", 2026", parsed.get(1).getTags());
        assertEquals("text #inline", parsed.get(1).getText());
        assertEquals("", parsed.get(0).getTags());
    }

    @Test
    public void olderHeadersHaveNoTags() throws Exception {
        assertEquals("", read(V2_HEADER + v2Row("5", "1", "3")).get(0).getTags());
    }
}
