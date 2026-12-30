package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** JVM tests for {@link ExportText}: which entries are saved, what the file says, its name. */
public class ExportTextTest {

  private static final ExportText.Words WORDS = new ExportText.Words() {
    @Override
    public String mood(int mood) {
      return "Mood: " + mood;
    }

    @Override
    public String favourite() {
      return "Favourite";
    }

    @Override
    public String tags(String tags) {
      return "Tags: " + tags;
    }

    @Override
    public String moodName(int mood) {
      return "mood " + mood;
    }

    @Override
    public String favouriteInLine(boolean first) {
      return first ? "Favourite" : "favourite";
    }

    @Override
    public String entries(int count) {
      return count + " entries";
    }

    @Override
    public String page(int page, int pages) {
      return page + " of " + pages;
    }

    @Override
    public String contents() {
      return "Contents";
    }
  };

  private static final ExportText.Heading HEADING =
      new ExportText.Heading("March 2026", Arrays.asList("2 entries", "Saved today"));

  /** @param month 0-based */
  private static EntryRow row(int year, int month, int day, String title, String text) {
    EntryRow row = new EntryRow();
    row.id = UUID.randomUUID();
    row.year = year;
    row.month = month;
    row.day = day;
    row.title = title;
    row.text = text;
    return row;
  }

  private static String write(EntryRow... rows) throws IOException {
    StringBuilder out = new StringBuilder();
    ExportText.write(out, HEADING, Arrays.asList(rows), WORDS, Locale.UK, count -> {});
    return out.toString();
  }

  @Test
  public void writesHeadingThenEveryPartOfTheEntries() throws IOException {
    EntryRow full = row(2026, 2, 1, "A trip", "First line\n\nनमस्ते 😀 #hills");
    full.mood = 4;
    full.favorite = true;
    full.tags = Tags.encode(Arrays.asList("travel", "family"));
    EntryRow plain = row(2026, 2, 2, null, "Only text");
    String line = "\n----------------------------------------\n\n";
    String monthLine = "========================================\n";
    assertEquals("March 2026\n2 entries\nSaved today\n\n"
        + monthLine + "March 2026, 2 entries\n" + monthLine + "\n" + ExportText.date(2026, 2, 1, Locale.UK) + "\nA trip\nMood: 4\nFavourite\nTags: "
        + String.join(", ", Tags.decode(full.tags)) + "\n\nFirst line\n\nनमस्ते 😀 #hills\n"
        + line + ExportText.date(2026, 2, 2, Locale.UK) + "\n\nOnly text\n", write(full, plain));
  }

  /** Each month once, in the order of the entries, and the same month of two years apart. */
  @Test
  public void months_haveAHeadingWithTheirNumberOfEntries() throws IOException {
    EntryRow[] rows = {row(2023, 1, 31, "Impossible", "a"), row(2025, 2, 1, "b", "b"),
        row(2026, 2, 1, "c", "c"), row(2026, 2, 1, "d", "d"), row(2026, 3, 1, "e", "e")};
    List<ExportText.Month> months = ExportText.months(Arrays.asList(rows));
    List<String> found = new ArrayList<>();
    for (ExportText.Month month : months) {
      found.add(month.name(Locale.UK) + " " + month.count + " " + month.first);
    }
    assertEquals(Arrays.asList("February 2023 1 0", "March 2025 1 1", "March 2026 2 2",
        "April 2026 1 4"), found);
    String text = write(rows);
    int last = -1;
    for (String heading : new String[]{"February 2023, 1 entries", "March 2025, 1 entries",
        "March 2026, 2 entries", "April 2026, 1 entries"}) {
      int at = text.indexOf("\n" + heading + "\n");
      assertTrue(heading, at > last);
      assertEquals(heading, at, text.lastIndexOf("\n" + heading + "\n"));
      last = at;
    }
  }

  @Test
  public void line_hasMoodStarAndTagsInOne() {
    EntryRow row = row(2026, 2, 1, "x", "x");
    assertEquals("", ExportText.entry(row, WORDS, Locale.UK).line);
    row.favorite = true;
    row.tags = Tags.encode(Arrays.asList("travel"));
    assertEquals("Favourite, travel", ExportText.entry(row, WORDS, Locale.UK).line);
    row.mood = 5;
    ExportText.Entry entry = ExportText.entry(row, WORDS, Locale.UK);
    assertEquals("mood 5, favourite, travel", entry.line);
    assertEquals(5, entry.mood);
  }

  @Test
  public void entryWithoutTextOrTitle_hasOnlyItsDate() throws IOException {
    assertTrue(write(row(2026, 2, 1, "  ", null)).endsWith(
        "\n\n" + ExportText.date(2026, 2, 1, Locale.UK) + "\n"));
  }

  @Test
  public void longText_isWhole_andLineBreaksAreAllTheSame() throws IOException {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 5_000; i++) text.append("word").append(i).append(i % 50 == 0 ? "\r\n" : " ");
    String written = write(row(2026, 2, 1, "Long", text.toString()));
    assertTrue(written.contains(text.toString().replace("\r\n", "\n")));
    assertEquals(-1, written.indexOf('\r'));
    assertEquals("a\nb", ExportText.entry(row(2026, 2, 1, null, "a\rb"), WORDS, Locale.UK).text);
  }

  @Test
  public void date_hasTheWeekday_unlessTheDateDoesNotExist() {
    assertTrue(ExportText.date(2026, 2, 1, Locale.UK).startsWith("Sunday"));
    assertEquals("31 February 2026", ExportText.date(2026, 1, 31, Locale.UK));
  }

  @Test
  public void progress_countsTheEntries() throws IOException {
    List<Integer> counts = new ArrayList<>();
    ExportText.write(new StringBuilder(), HEADING,
        Arrays.asList(row(2026, 2, 1, "a", "a"), row(2026, 2, 2, "b", "b")), WORDS, Locale.UK,
        counts::add);
    assertEquals(Arrays.asList(1, 2), counts);
  }

  @Test
  public void select_isOldestFirst_andWithoutAnythingToLookForTheWholeDiary() {
    EntryRow first = row(2025, 5, 1, "Rain", "x");
    EntryRow second = row(2026, 2, 1, "Rain again", "x");
    EntryRow third = row(2026, 2, 9, "Sun", "x");
    List<EntryRow> all = Arrays.asList(first, second, third);
    assertEquals(all, ExportText.select(all, null, SearchFilter.NONE));
    assertEquals(all, ExportText.select(all, "  ", SearchFilter.NONE));
    assertEquals(Arrays.asList(first, second), ExportText.select(all, "rain", SearchFilter.NONE));
    assertEquals(Arrays.asList(second, third),
        ExportText.select(all, null, SearchFilter.NONE.withYear(2026)));
    assertEquals(Collections.singletonList(second),
        ExportText.select(all, "RAIN", SearchFilter.NONE.withYear(2026)));
  }

  @Test
  public void fileName_keepsLettersOfEveryScript_andDropsWhatASystemMayRefuse() {
    assertEquals("Diary March 2026", ExportText.fileName("Diary March 2026", "Diary"));
    assertEquals("Diary यात्रा", ExportText.fileName("Diary यात्रा", "Diary"));
    assertEquals("Diary a b c d", ExportText.fileName("Diary a/b\\c:d?", "Diary"));
    assertEquals("Diary x", ExportText.fileName("Diary ..\n\"x\" 😀 ", "Diary"));
    assertEquals("Diary", ExportText.fileName("/:*", "Diary"));
  }

  @Test
  public void fileName_isNotTooLong_andNeverSplitsALetter() {
    StringBuilder letters = new StringBuilder("a");
    for (int i = 0; i < 100; i++) letters.appendCodePoint(0x20000); // two chars each
    String name = ExportText.fileName(letters.toString(), "Diary");
    assertTrue(name.length() <= 60);
    assertEquals(name.length(), 1 + 2 * (name.codePointCount(0, name.length()) - 1));
  }

  /** Old versions kept an entry in its month although its date was in another one. */
  @Test
  public void aMonthHasTheSameEntriesAsItsList() {
    UUID march = UUID.randomUUID();
    EntryRow otherDate = row(2026, 1, 28, "Dated in February", "x");
    otherDate.folder = march;
    EntryRow inMarch = row(2026, 2, 5, "In March", "x");
    inMarch.folder = march;
    EntryRow elsewhere = row(2026, 2, 6, "In another month", "x");
    elsewhere.folder = UUID.randomUUID();
    SearchFilter filter = SearchFilter.decode(SearchFilter.NONE.withFolder(march).encode());
    assertEquals(Arrays.asList(otherDate, inMarch),
        ExportText.select(Arrays.asList(otherDate, inMarch, elsewhere), null, filter));
  }
}
