package io.github.satyanshs.digitaldiary;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Encodes and decodes the diary as CSV: the plain-text payload of a backup. Plain Java with no
 * Android dependencies, so it is covered by local unit tests ({@code DiaryBackupTest}).
 *
 * <p>Since v3.0 backups are not written as plain CSV any more: {@link BackupFiles} gzips this
 * CSV and {@link BackupCrypto} encrypts it with the user's backup password into a
 * {@code .ddbackup} file (layout in {@code docs/SECURITY.md}). On import, {@link BackupFiles}
 * decrypts {@code .ddbackup} files and still accepts unencrypted CSV and legacy {@code ==>>}
 * files from older versions (after the user confirms), passing their text to {@link #read}.
 *
 * <h2>Current format, header v3 (written by {@link #write} since v6.0)</h2>
 * Standard CSV (RFC 4180 quoting; a small reader/writer in this class since v5.0, replacing the
 * opencsv library, same output byte for byte), UTF-8 when used by
 * {@link BackupFiles}. The first row is the header, then one row per {@code diary_table} row
 * (month folders and day entries alike):
 * <pre>
 *   "day","month","year","id","group","desc","text","created_at","updated_at","favorite","mood","tags"
 *   "1","0","2021","&lt;uuid&gt;","843e44ed-6e97-4930-858f-12ead8dea0bf","","","0","0","0","",""
 *   "14","0","2021","&lt;uuid&gt;","&lt;folder uuid&gt;","Title","Body, with ""quotes""
 *   and newlines","1734690000000","1734690100000","1","4","family"
 * </pre>
 * {@code created_at}/{@code updated_at} are epoch milliseconds ({@code 0} = unknown),
 * {@code favorite} is {@code 0} or {@code 1}, {@code mood} is {@code 1}-{@code 5} or empty (none),
 * {@code tags} are the added tags separated by {@code \n} ({@link Tags#encode}); #words are in the
 * text and not repeated there. Entries in the trash are not part of a backup.
 *
 * <h2>Header v2 (read-only, files exported by v5.0 and v5.1)</h2>
 * The same without {@code tags}.
 *
 * <h2>Header v1 (read-only, files exported by v2.0-v4.0)</h2>
 * The same without the last five columns: {@code "day","month","year","id","group","desc","text"}.
 * Rows read from it get the defaults (timestamps 0, not a favourite, no mood, no tags).
 * {@link #HEADER_V1} files are still read; the header decides how many fields each row has.
 * Drafts ({@link EntryDraft}) are never part of a backup.
 * Every field is quoted; quotes inside a field are doubled; commas, newlines and any other text
 * are kept verbatim inside the quotes. Records end with {@code \n}. On reading, {@code \r\n}
 * line ends are also accepted (e.g. a file re-saved on Windows); as a consequence a
 * carriage return inside a field is read back as {@code \n} (Android text fields use
 * {@code \n} anyway).
 * {@code month} is 0-based (see {@link DiaryEntry#getMonth()}); {@code id}/{@code group} are
 * UUID strings; a {@code null} desc/text is written as an empty string, a {@code null} group as
 * an empty field.
 *
 * <h2>Legacy format (read-only, files exported before v2.0)</h2>
 * Every field of every row followed by the literal delimiter {@code ==>>}, no header, no record
 * separator and no escaping:
 * <pre>
 *   day==>>month==>>year==>>id==>>group==>>desc==>>text==>>day==>>month==>>...
 * </pre>
 * {@link #read} detects the format from the first characters (a header row means the current
 * format; anything else is treated as legacy) so old backups still restore. Legacy text that
 * itself contained {@code ==>>} is ambiguous; such files usually fail validation and are rejected.
 *
 * <h2>Validation</h2>
 * {@link #read} parses and validates the whole file before returning, and throws
 * {@link BackupFormatException} on the first bad row, so callers can import all-or-nothing.
 * Each row needs exactly as many fields as the header (7, 11 or 12); day 1-31, month 0-11, year
 * 1-9999 (integers); id a UUID; group a UUID or empty; timestamps integers &ge; 0; favorite 0/1;
 * mood empty or 1-5. An empty {@code group} is repaired (see {@link #parseRow}).
 *
 * <p>{@link #read} only checks the format, so an export can always be read back and verified.
 * The rules for importing ({@link #checkImportable}: title and text length, real calendar dates)
 * are applied by the import flow before anything is written.
 *
 * <p>When adding a column to {@link DiaryEntry}: add a new header version (append the column),
 * update {@link #toRow} and {@link #parseRow}, and keep accepting the older (shorter) headers so
 * existing backups still load.
 */
public final class DiaryBackup {
    /** Header of v2.0-v4.0 backups (still read); also the field order of legacy records. */
    public static final String[] HEADER_V1 = {"day", "month", "year", "id", "group", "desc", "text"};

    /** Header row of the current format (v5.0+); also the column order of every data row. */
    public static final String[] HEADER_V2 = {"day", "month", "year", "id", "group", "desc", "text",
            "created_at", "updated_at", "favorite", "mood"};

    /** Columns written since 6.0: {@link #HEADER_V2} plus the added tags ({@link Tags#encode}). */
    public static final String[] HEADER = {"day", "month", "year", "id", "group", "desc", "text",
            "created_at", "updated_at", "favorite", "mood", "tags"};

    /** Field delimiter of the legacy (pre-v2.0) format. */
    static final String LEGACY_DELIMITER = "==>>";

    /** Number of fields per record of the legacy format and of header v1. */
    private static final int FIELD_COUNT_V1 = HEADER_V1.length;

    /** Byte order mark that some editors (e.g. Excel) put at the start of UTF-8 files. */
    private static final char BOM = '\uFEFF';

    private DiaryBackup() {}

    /** Thrown by {@link #read} when the file is not a valid backup in either format. */
    public static final class BackupFormatException extends Exception {
        public BackupFormatException(String message) {
            super(message);
        }
    }

    /**
     * Writes {@code entries} in the current CSV format (header first). Flushes but does not
     * close {@code out}; the caller owns it.
     *
     * @throws IOException if writing to {@code out} fails
     */
    public static void write(List<DiaryEntry> entries, Writer out) throws IOException {
        StringBuilder line = new StringBuilder();
        writeRecord(HEADER, line, out);
        for (DiaryEntry entry : entries) {
            writeRecord(toRow(entry), line, out);
        }
        out.flush();
    }

    /** Writes one record: every field quoted, quotes doubled, fields joined by ',', then "\n". */
    private static void writeRecord(String[] fields, StringBuilder line, Writer out)
            throws IOException {
        line.setLength(0);
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) line.append(',');
            line.append('"');
            String f = fields[i];
            for (int j = 0; j < f.length(); j++) {
                char c = f.charAt(j);
                if (c == '"') line.append('"');
                line.append(c);
            }
            line.append('"');
        }
        line.append('\n');
        out.append(line);
    }

    /**
     * Reads a whole backup in either format (see class docs). Nothing is returned unless every
     * row is valid. An empty file (legacy export of an empty diary) or a header-only file gives an
     * empty list. Does not close {@code in}; the caller owns it.
     *
     * @throws BackupFormatException if the content is not a valid backup
     * @throws IOException           if reading from {@code in} fails
     */
    public static List<DiaryEntry> read(Reader in) throws IOException, BackupFormatException {
        String content = readFully(in);
        if (!content.isEmpty() && content.charAt(0) == BOM) {
            content = content.substring(1);
        }
        if (looksLikeCsvHeader(content)) {
            return readCsv(content);
        }
        return readLegacy(content);
    }

    /** @return the CSV row for one entry, in {@link #HEADER} order. */
    static String[] toRow(DiaryEntry entry) {
        return new String[]{
                String.valueOf(entry.getDay()),
                String.valueOf(entry.getMonth()),
                String.valueOf(entry.getYear()),
                String.valueOf(entry.getId()),
                entry.getGroup() == null ? "" : entry.getGroup().toString(),
                entry.getDesc() == null ? "" : entry.getDesc(),
                entry.getText() == null ? "" : entry.getText(),
                String.valueOf(entry.getCreatedAt()),
                String.valueOf(entry.getUpdatedAt()),
                entry.isFavorite() ? "1" : "0",
                entry.getMood() == null ? "" : String.valueOf(entry.getMood()),
                entry.getTags()
        };
    }

    /** Header detection: the current format starts with {@code day,} or {@code "day",}; legacy files start with a number. */
    private static boolean looksLikeCsvHeader(String content) {
        return content.startsWith(HEADER[0] + ",") || content.startsWith("\"" + HEADER[0] + "\",");
    }

    private static List<DiaryEntry> readCsv(String content) throws BackupFormatException {
        List<String[]> records = parseCsv(content);
        String[] header = records.isEmpty() ? null : records.get(0);
        if (header == null
                || !(Arrays.equals(HEADER, header) || Arrays.equals(HEADER_V2, header)
                        || Arrays.equals(HEADER_V1, header))) {
            throw new BackupFormatException("Unexpected header row");
        }
        final int fieldCount = header.length;
        List<DiaryEntry> entries = new ArrayList<>();
        for (int i = 1; i < records.size(); i++) {
            String[] row = records.get(i);
            // Tolerate blank lines (e.g. a trailing empty line added by an editor).
            if (row.length == 1 && row[0].trim().isEmpty()) continue;
            entries.add(parseRow(row, fieldCount, "row " + (i + 1)));
        }
        return entries;
    }

    /**
     * Splits RFC 4180 CSV into records. Fields may be quoted ({@code "..."}, with {@code ""} for a
     * quote inside) or not. A record ends at {@code \n}, {@code \r\n} or {@code \r} outside
     * quotes; inside quotes each of those line ends is kept as {@code \n}. A line end at the very
     * end of the input does not start another record; an empty line gives a record with one empty
     * field.
     *
     * @throws BackupFormatException on an unterminated quoted field, or text between a closing
     *     quote and the next separator
     */
    static List<String[]> parseCsv(String s) throws BackupFormatException {
        List<String[]> records = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        final int n = s.length();
        int i = 0;
        int record = 1;
        if (n == 0) return records;
        while (true) {
            // At the start of a field.
            field.setLength(0);
            if (i < n && s.charAt(i) == '"') {
                i++;
                while (true) {
                    if (i >= n) {
                        throw new BackupFormatException("Malformed CSV: unterminated quote in record "
                                + record);
                    }
                    char c = s.charAt(i++);
                    if (c == '"') {
                        if (i < n && s.charAt(i) == '"') {
                            field.append('"');
                            i++;
                        } else {
                            break; // closing quote
                        }
                    } else if (c == '\r') {
                        if (i < n && s.charAt(i) == '\n') i++;
                        field.append('\n');
                    } else {
                        field.append(c);
                    }
                }
                if (i < n) {
                    char c = s.charAt(i);
                    if (c != ',' && c != '\n' && c != '\r') {
                        throw new BackupFormatException("Malformed CSV: text after a closing quote in record "
                                + record);
                    }
                }
            } else {
                while (i < n) {
                    char c = s.charAt(i);
                    if (c == ',' || c == '\n' || c == '\r') break;
                    field.append(c);
                    i++;
                }
            }
            fields.add(field.toString());
            if (i >= n) {
                records.add(fields.toArray(new String[0]));
                return records;
            }
            char sep = s.charAt(i++);
            if (sep == ',') continue;
            // Line end: \n, \r\n or \r.
            if (sep == '\r' && i < n && s.charAt(i) == '\n') i++;
            records.add(fields.toArray(new String[0]));
            fields = new ArrayList<>();
            record++;
            if (i >= n) return records;
        }
    }

    private static List<DiaryEntry> readLegacy(String content) throws BackupFormatException {
        List<DiaryEntry> entries = new ArrayList<>();
        if (content.trim().isEmpty()) return entries;

        // Every field is followed by "==>>", so a valid file splits into 7n tokens plus one
        // trailing token that is empty (or whitespace, e.g. a newline added by an editor).
        String[] tokens = content.split(LEGACY_DELIMITER, -1);
        int fieldTokens = tokens.length - 1;
        if (fieldTokens % FIELD_COUNT_V1 != 0 || !tokens[fieldTokens].trim().isEmpty()) {
            throw new BackupFormatException(
                    "Not a diary backup (no header row, and not a valid legacy ==>> file)");
        }
        for (int i = 0; i < fieldTokens; i += FIELD_COUNT_V1) {
            String[] row = Arrays.copyOfRange(tokens, i, i + FIELD_COUNT_V1);
            entries.add(parseRow(row, FIELD_COUNT_V1, "record " + (i / FIELD_COUNT_V1 + 1)));
        }
        return entries;
    }

    /**
     * Validates one record (fields in {@link #HEADER} order; only the first 7 when
     * {@code fieldCount} is that of {@link #HEADER_V1}) and builds the entry.
     */
    static DiaryEntry parseRow(String[] row, int fieldCount, String where)
            throws BackupFormatException {
        if (row.length != fieldCount) {
            throw new BackupFormatException(where + ": expected " + fieldCount
                    + " fields but found " + row.length);
        }
        DiaryEntry entry = new DiaryEntry();
        entry.setDay(parseInt(row[0], 1, 31, "day", where));
        entry.setMonth(parseInt(row[1], 0, 11, "month", where));
        entry.setYear(parseInt(row[2], 1, 9999, "year", where));
        entry.setId(parseUuid(row[3], "id", where));
        String group = row[4].trim();
        // B4: an empty group used to reach the database as null and crash the import. Such a
        // row can only be a day entry (folders carry FOLDER_GROUP), so it gets a fresh folder id
        // that matches nothing: the import treats it like any entry whose folder is missing and
        // files it under the month of its date (ImportPlanner, B6).
        entry.setGroup(group.isEmpty() ? UUID.randomUUID() : parseUuid(group, "group", where));
        entry.setDesc(row[5]);
        entry.setText(row[6]);
        if (fieldCount >= HEADER_V2.length) {
            entry.setCreatedAt(parseLong(row[7], "created_at", where));
            entry.setUpdatedAt(parseLong(row[8], "updated_at", where));
            entry.setFavorite(parseInt(row[9], 0, 1, "favorite", where) == 1);
            String mood = row[10].trim();
            entry.setMood(mood.isEmpty() ? null
                    : parseInt(mood, DiaryEntry.MOOD_MIN, DiaryEntry.MOOD_MAX, "mood", where));
        }
        if (fieldCount >= HEADER.length) entry.setTags(Tags.encode(Tags.decode(row[11])));
        return entry;
    }

    /**
     * Checks the rules a row must meet to be imported, beyond the file format: title at most
     * {@link DiaryEntry#MAX_TITLE_LENGTH} and text at most {@link DiaryEntry#MAX_TEXT_LENGTH}
     * characters (B5), and for day entries a date that exists (B7: no 31 February, 29 February
     * only in leap years). Month folders only need month/year, which {@link #read} checked.
     * The first failing row rejects the whole import; nothing is truncated or dropped.
     *
     * @throws BackupException {@link BackupException.Reason#ENTRY_TOO_LONG} or
     *     {@link BackupException.Reason#INVALID_DATE}, with the row's date
     *     ({@link #dateLabel}, e.g. {@code 2021-02-31}) as {@link BackupException#getDetail()}
     */
    public static void checkImportable(List<DiaryEntry> rows) throws BackupException {
        for (DiaryEntry row : rows) {
            String desc = row.getDesc();
            String text = row.getText();
            if ((desc != null && desc.length() > DiaryEntry.MAX_TITLE_LENGTH)
                    || (text != null && text.length() > DiaryEntry.MAX_TEXT_LENGTH)) {
                throw new BackupException(BackupException.Reason.ENTRY_TOO_LONG,
                        "Entry too long", dateLabel(row));
            }
            if (!row.isFolder() && !isRealDate(row.getYear(), row.getMonth(), row.getDay())) {
                throw new BackupException(BackupException.Reason.INVALID_DATE,
                        "Impossible date", dateLabel(row));
            }
        }
    }

    /**
     * @param month 0-based
     * @return true if {@code day} exists in that month of the (proleptic/Julian-Gregorian)
     *     calendar used by the app's date pickers ({@link java.util.GregorianCalendar})
     */
    static boolean isRealDate(int year, int month, int day) {
        if (month < 0 || month > 11 || day < 1) return false;
        java.util.GregorianCalendar cal = new java.util.GregorianCalendar(year, month, 1);
        return day <= cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
    }

    /** @return {@code yyyy-mm-dd} with a 1-based month, e.g. {@code 2021-02-31}; never contains text. */
    static String dateLabel(DiaryEntry row) {
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d",
                row.getYear(), row.getMonth() + 1, row.getDay());
    }

    private static long parseLong(String value, String field, String where)
            throws BackupFormatException {
        try {
            long n = Long.parseLong(value.trim());
            if (n < 0) {
                throw new BackupFormatException(where + ": " + field + " out of range: " + n);
            }
            return n;
        } catch (NumberFormatException e) {
            throw new BackupFormatException(where + ": invalid " + field + ": \"" + value + "\"");
        }
    }

    private static int parseInt(String value, int min, int max, String field, String where)
            throws BackupFormatException {
        try {
            int n = Integer.parseInt(value.trim());
            if (n < min || n > max) {
                throw new BackupFormatException(where + ": " + field + " out of range: " + n);
            }
            return n;
        } catch (NumberFormatException e) {
            throw new BackupFormatException(where + ": invalid " + field + ": \"" + value + "\"");
        }
    }

    private static UUID parseUuid(String value, String field, String where) throws BackupFormatException {
        String v = value.trim();
        // UUID.fromString is lenient about short groups (e.g. "1-2-3-4-5"), so check the length too.
        if (v.length() == 36) {
            try {
                return UUID.fromString(v);
            } catch (IllegalArgumentException ignored) {
                // fall through to the error below
            }
        }
        throw new BackupFormatException(where + ": invalid " + field + ": \"" + value + "\"");
    }

    private static String readFully(Reader in) throws IOException {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            sb.append(buf, 0, n);
        }
        return sb.toString();
    }
}
