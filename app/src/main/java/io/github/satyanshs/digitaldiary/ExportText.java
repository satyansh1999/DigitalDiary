package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * What {@link TextExport} writes, as plain text: which entries, the heading, the parts of an entry
 * and the name of the file (pure Java). {@link ExportPdf} puts the same parts on pages.
 */
final class ExportText {

  /** The words around the entries, which come from the app's texts. */
  interface Words {
    @NonNull
    String mood(int mood);

    @NonNull
    String favourite();

    /** @param tags for example "travel, work" */
    @NonNull
    String tags(@NonNull String tags);
  }

  /** The first lines of the file. */
  static final class Heading {
    @NonNull final String name;
    /** Number of entries and the date of saving, one line each. */
    @NonNull final List<String> lines;

    Heading(@NonNull String name, @NonNull List<String> lines) {
      this.name = name;
      this.lines = lines;
    }
  }

  /** One entry in the order in which it is written. */
  static final class Entry {
    @NonNull final String date;
    /** "" if it has none. */
    @NonNull final String title;
    /** Mood, star and added tags, one line each; those it doesn't have are left out. */
    @NonNull final List<String> details;
    /** The whole text, with \n as the only line break. */
    @NonNull final String text;

    private Entry(@NonNull String date, @NonNull String title, @NonNull List<String> details,
                  @NonNull String text) {
      this.date = date;
      this.title = title;
      this.details = details;
      this.text = text;
    }
  }

  /** Called after each entry. */
  interface Progress {
    void onWritten(int count);
  }

  private static final int MAX_NAME_LENGTH = 60;
  private static final String LINE = "----------------------------------------";

  private ExportText() {}

  /**
   * The entries to write, oldest first. With neither text nor filter: the whole diary.
   *
   * @param rows in reading order (oldest first)
   */
  @NonNull
  static List<EntryRow> select(@NonNull List<EntryRow> rows, @Nullable String query,
                               @NonNull SearchFilter filter) {
    if (filter.isEmpty() && TextFold.fold(query).trim().isEmpty()) return new ArrayList<>(rows);
    List<EntryRow> found = EntrySearch.find(rows, query, filter);
    Collections.reverse(found);
    return found;
  }

  @NonNull
  static Entry entry(@NonNull EntryRow row, @NonNull Words words, @NonNull Locale locale) {
    List<String> details = new ArrayList<>();
    if (row.mood != null) details.add(words.mood(row.mood));
    if (row.favorite) details.add(words.favourite());
    List<String> tags = Tags.decode(row.tags);
    if (!tags.isEmpty()) {
      StringBuilder list = new StringBuilder();
      for (String tag : tags) list.append(list.length() == 0 ? "" : ", ").append(tag);
      details.add(words.tags(list.toString()));
    }
    return new Entry(date(row.year, row.month, row.day, locale), oneLineBreak(row.title).trim(),
        details, oneLineBreak(row.text));
  }

  /** The full date with its weekday; dates that don't exist (31 February) stay as they are. */
  @NonNull
  static String date(int year, int month, int day, @NonNull Locale locale) {
    return CalendarGrid.isValidDate(year, month, day)
        ? DateLabels.fullDate(year, month, day, locale)
        : day + " " + DateLabels.monthYear(month, year, locale);
  }

  @NonNull
  private static String oneLineBreak(@Nullable String text) {
    return text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
  }

  /** Writes the text file. */
  static void write(@NonNull Appendable out, @NonNull Heading heading,
                    @NonNull List<EntryRow> rows, @NonNull Words words, @NonNull Locale locale,
                    @NonNull Progress progress) throws IOException {
    out.append(heading.name).append('\n');
    for (String line : heading.lines) out.append(line).append('\n');
    for (int i = 0; i < rows.size(); i++) {
      Entry entry = entry(rows.get(i), words, locale);
      out.append('\n').append(LINE).append("\n\n").append(entry.date).append('\n');
      if (!entry.title.isEmpty()) out.append(entry.title).append('\n');
      for (String detail : entry.details) out.append(detail).append('\n');
      if (!entry.text.isEmpty()) out.append('\n').append(entry.text).append('\n');
      progress.onWritten(i + 1);
    }
  }

  /**
   * A file name without its ending: {@code name} with only letters, digits, spaces and a few
   * harmless signs, which every system accepts.
   *
   * @param name     for example "Diary March 2026"
   * @param fallback used when nothing is left
   */
  @NonNull
  static String fileName(@NonNull String name, @NonNull String fallback) {
    StringBuilder out = new StringBuilder();
    boolean space = false;
    for (int i = 0; i < name.length(); ) {
      int c = name.codePointAt(i);
      i += Character.charCount(c);
      if (!isAllowed(c)) {
        space = true;
        continue;
      }
      if (out.length() + 2 > MAX_NAME_LENGTH) break;
      if (space && out.length() > 0) out.append(' ');
      space = false;
      out.appendCodePoint(c);
    }
    return out.length() == 0 ? fallback : out.toString();
  }

  private static boolean isAllowed(int c) {
    if (Character.isLetterOrDigit(c) || c == '-' || c == '_') return true;
    int type = Character.getType(c); // vowel signs, as in Hindi
    return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK;
  }
}
