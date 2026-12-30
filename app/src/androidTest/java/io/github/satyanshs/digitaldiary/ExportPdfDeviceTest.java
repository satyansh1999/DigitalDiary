package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * {@link ExportPdf} makes files that Android can open, with and without a cover, and the number of
 * pages that it writes at their foot is the real one.
 */
@RunWith(AndroidJUnit4.class)
public class ExportPdfDeviceTest {

  private static final int[] COLOURS = {0xFFD9634C, 0xFFEBA27C, 0xFFE9D9A8, 0xFF86C2A5, 0xFF2FA084};

  /** Remembers the numbers of the pages. */
  private static final class Words implements ExportText.Words {
    final List<String> pages = new ArrayList<>();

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
      return tags;
    }

    @Override
    public String moodName(int mood) {
      return new String[]{"Awful", "Bad", "Okay", "Good", "Great"}[mood - 1];
    }

    @Override
    public String favouriteInLine(boolean first) {
      return "favourite";
    }

    @Override
    public String entries(int count) {
      return count + " entries";
    }

    @Override
    public String page(int page, int pages) {
      pages(page + " of " + pages);
      return "Page " + page + " of " + pages;
    }

    private void pages(String page) {
      pages.add(page);
    }

    @Override
    public String contents() {
      return "Contents";
    }
  }

  private static List<EntryRow> rows() {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 40; i++) {
      text.append("The café was quiet, 😀 and दिल्ली felt far away while I wrote another line. ");
      if (i % 9 == 8) text.append("\n\n");
    }
    List<EntryRow> rows = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      EntryRow row = new EntryRow();
      row.id = UUID.randomUUID();
      row.year = 2024 + i / 24;
      row.month = i / 2 % 12;
      row.day = 5 + i % 2 * 12;
      row.title = i % 5 == 4 ? null : "A day with a title, number " + i;
      row.text = i % 7 == 6 ? "" : text.substring(0, text.offsetByCodePoints(0, 60 + i % 6 * 320));
      row.mood = i % 6 == 0 ? null : (Integer) (i % 5 + 1);
      row.favorite = i % 4 == 1;
      if (i % 3 == 1) row.tags = Tags.encode(Arrays.asList("travel", "New York"));
      rows.add(row);
    }
    return rows;
  }

  private static int write(List<EntryRow> rows, ExportPdf.Cover cover, String name, Words words)
      throws Exception {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    File file = new File(context.getCacheDir(), name);
    try (FileOutputStream out = new FileOutputStream(file)) {
      ExportPdf.write(out, new ExportText.Heading("5 Jan 2024 – 17 Jun 2026",
              Arrays.asList(rows.size() + " entries", "Saved today")), cover, rows, words, COLOURS,
          Locale.UK, written -> assertTrue(written >= 0 && written <= rows.size()));
    }
    try (PdfRenderer pdf = new PdfRenderer(
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))) {
      return pdf.getPageCount();
    }
  }

  @Test
  public void pagesAreNumberedToTheLast() throws Exception {
    Words words = new Words();
    int count = write(rows(), null, "export-test.pdf", words);
    assertEquals(count, words.pages.size());
    assertEquals("1 of " + count, words.pages.get(0));
    assertEquals(count + " of " + count, words.pages.get(count - 1));
  }

  @Test
  public void coverHasNoNumber_andTheContentsFollow() throws Exception {
    Words words = new Words();
    int count = write(rows(), new ExportPdf.Cover("My diary", "5 January 2024 – 17 June 2026"),
        "export-test-cover.pdf", words);
    assertEquals(count - 1, words.pages.size());
    assertEquals("2 of " + count, words.pages.get(0));
    assertEquals(count, write(Collections.unmodifiableList(rows()),
        new ExportPdf.Cover("My diary", "x"), "export-test-cover.pdf", new Words()));
  }

  /** An entry of so many short lines. */
  private static EntryRow row(int year, int month, int day, int lines) {
    EntryRow row = new EntryRow();
    row.id = UUID.randomUUID();
    row.year = year;
    row.month = month;
    row.day = day;
    StringBuilder text = new StringBuilder("line");
    for (int i = 1; i < lines; i++) text.append("\nline");
    row.text = text.toString();
    return row;
  }

  @Test
  public void eachMonthBeginsAPage() throws Exception {
    List<EntryRow> rows = Arrays.asList(row(2024, 0, 5, 2), row(2024, 1, 5, 2), row(2024, 1, 6, 2),
        row(2025, 1, 5, 2));
    assertEquals(3, write(rows, null, "export-test.pdf", new Words()));
  }

  /** Three of 24 lines would take two pages if they were divided. */
  @Test
  public void entryThatDoesNotFitBeginsTheNextPage() throws Exception {
    List<EntryRow> rows = Arrays.asList(row(2024, 0, 5, 24), row(2024, 0, 6, 24), row(2024, 0, 7, 24));
    assertEquals(3, write(rows, null, "export-test.pdf", new Words()));
  }
}
