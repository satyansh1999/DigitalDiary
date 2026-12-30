package io.github.satyanshs.digitaldiary;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Build;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristic;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;

/**
 * Puts the entries of {@link TextExport} on A4 pages like a printed journal, on white whatever the
 * theme: a heading for each month, the day in the left margin, and next to it the title, one line
 * with the mood, star and tags, and the text. At the foot are the dates and "Page 3 of 9". A cover
 * and a list of the months can come first. Android lays out the lines, so Hindi, emoji and
 * right-to-left text look as they do in the app.
 *
 * <p>One paragraph is laid out at a time and lines are never divided between pages, so an entry of
 * any length flows on without a lost or cut line, and only the finished pages stay in memory.
 *
 * <p>The number of pages and the pages of the months are only known at the end, so everything is
 * done twice: first only measured ({@link #mDocument} is null), then drawn.
 */
final class ExportPdf {

  /** The first page, followed by the list of the months. */
  static final class Cover {
    @NonNull final String title;
    /** "1 March 2026 – 18 April 2026". */
    @NonNull final String dates;

    Cover(@NonNull String title, @NonNull String dates) {
      this.title = title;
      this.dates = dates;
    }
  }

  // Points, 72 to an inch.
  private static final int PAGE_WIDTH = 595;
  private static final int PAGE_HEIGHT = 842;
  private static final int MARGIN = 56;
  private static final int WIDTH = PAGE_WIDTH - 2 * MARGIN;
  private static final int BOTTOM = PAGE_HEIGHT - 72;
  private static final int FOOTER_Y = PAGE_HEIGHT - 38;
  /** The column of the day, and where the entries begin. */
  private static final int DAY_WIDTH = 48;
  private static final int ENTRY_X = MARGIN + DAY_WIDTH + 8;
  private static final int ENTRY_WIDTH = PAGE_WIDTH - MARGIN - ENTRY_X;
  /** Least height of an entry, for its day and weekday. */
  private static final int DAY_HEIGHT = 36;
  private static final int COVER_Y = 270;
  private static final float LINE_SPACING = 1.3f;
  private static final int LINE_GAP = 3;
  private static final int ENTRY_GAP = 20;
  private static final int MONTH_GAP = 30;
  private static final int CONTENTS_LINE = 22;
  private static final float DOT_RADIUS = 3.5f;
  private static final int DOT_SPACE = 13;

  private static final int INK = Color.rgb(0x22, 0x22, 0x22);
  private static final int GREY = Color.rgb(0x5F, 0x5F, 0x5F);

  private final TextPaint mCoverTitle = paint(30, false, INK);
  private final TextPaint mHeading = paint(21, false, INK);
  private final TextPaint mDay = paint(24, false, INK);
  private final TextPaint mTitle = paint(14, true, INK);
  private final TextPaint mText = paint(11, false, INK);
  private final TextPaint mSmall = paint(9.5f, false, GREY);
  private final Paint mShape = new Paint(Paint.ANTI_ALIAS_FLAG);

  private final ExportText.Heading mHead;
  @Nullable private final Cover mCover;
  private final List<EntryRow> mRows;
  private final List<ExportText.Month> mMonths;
  private final ExportText.Words mWords;
  private final int[] mMoodColours;
  private final Locale mLocale;

  /** Null while only measuring. */
  @Nullable private PdfDocument mDocument;
  @Nullable private PdfDocument.Page mPage;
  private int mPageNumber;
  private float mY;
  /** From measuring: the number of pages, and the page on which each month begins. */
  private int mPages;
  private final int[] mMonthPages;

  private ExportPdf(@NonNull ExportText.Heading head, @Nullable Cover cover,
                    @NonNull List<EntryRow> rows, @NonNull ExportText.Words words,
                    @NonNull int[] moodColours, @NonNull Locale locale) {
    mHead = head;
    mCover = cover;
    mRows = rows;
    mMonths = ExportText.months(rows);
    mMonthPages = new int[mMonths.size()];
    mWords = words;
    mMoodColours = moodColours;
    mLocale = locale;
  }

  /**
   * @param heading     its name is at the foot of the pages, its lines on the cover, or else at
   *                    the end
   * @param cover       null for none
   * @param rows        oldest first
   * @param moodColours of the moods 1 to 5
   */
  static void write(@NonNull OutputStream out, @NonNull ExportText.Heading heading,
                    @Nullable Cover cover, @NonNull List<EntryRow> rows,
                    @NonNull ExportText.Words words, @NonNull int[] moodColours,
                    @NonNull Locale locale, @NonNull ExportText.Progress progress)
      throws IOException {
    ExportPdf pdf = new ExportPdf(heading, cover, rows, words, moodColours, locale);
    int count = rows.size();
    // Measuring takes about as long as drawing: half of the progress each.
    pdf.writePages(done -> progress.onWritten(done / 2));
    pdf.mPages = pdf.mPageNumber;
    pdf.mDocument = new PdfDocument();
    try {
      pdf.writePages(done -> progress.onWritten((count + done) / 2));
      pdf.mDocument.writeTo(out);
    } finally {
      pdf.finishPage(); // else closing fails and hides what went wrong
      pdf.mDocument.close();
    }
  }

  private void writePages(@NonNull ExportText.Progress progress) {
    mPageNumber = 0;
    if (mCover != null) {
      newPage();
      drawCover(mCover);
      newPage();
      drawContents();
    }
    newPage();
    int next = 0;
    for (int i = 0; i < mRows.size(); i++) {
      EntryRow row = mRows.get(i);
      if (next < mMonths.size() && mMonths.get(next).first == i) {
        drawMonth(next++, row);
      } else {
        startEntry(row, ENTRY_GAP, 0);
      }
      drawEntry(row);
      progress.onWritten(i + 1);
    }
    if (mCover == null) {
      mY += ENTRY_GAP;
      for (String line : mHead.lines) draw(line, mSmall, ENTRY_X, ENTRY_WIDTH);
    }
    finishPage();
  }

  // --- Cover and contents ----------------------------------------------------------------------------

  private void drawCover(@NonNull Cover cover) {
    mY = COVER_Y;
    drawCentred(cover.title, mCoverTitle);
    mY += 14;
    if (mPage != null) {
      mShape.setStyle(Paint.Style.FILL);
      mShape.setColor(INK);
      mPage.getCanvas().drawRect(PAGE_WIDTH / 2f - 20, mY, PAGE_WIDTH / 2f + 20, mY + 1, mShape);
    }
    mY += 20;
    drawCentred(cover.dates, mText);
    mY += 24;
    for (String line : mHead.lines) drawCentred(line, mSmall);
  }

  private void drawCentred(@NonNull String text, @NonNull TextPaint paint) {
    StaticLayout layout = layout(text, paint, WIDTH, Layout.Alignment.ALIGN_CENTER,
        TextDirectionHeuristics.FIRSTSTRONG_LTR);
    draw(layout, MARGIN, mY);
    mY += layout.getHeight() + LINE_GAP;
  }

  /** A line for each month: its name, the number of its entries, its page. */
  private void drawContents() {
    draw(mWords.contents(), mHeading, MARGIN, WIDTH);
    mY += 10;
    int year = mMonths.isEmpty() ? 0 : mMonths.get(0).year;
    for (int i = 0; i < mMonths.size(); i++) {
      ExportText.Month month = mMonths.get(i);
      if (month.year != year) mY += CONTENTS_LINE / 2f;
      year = month.year;
      if (mY + CONTENTS_LINE > BOTTOM) newPage();
      if (mPage != null) {
        float baseline = mY + 14;
        Canvas canvas = mPage.getCanvas();
        canvas.drawText(month.name(mLocale), MARGIN, baseline, mText);
        canvas.drawText(mWords.entries(month.count), MARGIN + WIDTH / 2f, baseline, mSmall);
        String page = String.format(mLocale, "%d", mMonthPages[i]);
        canvas.drawText(page, MARGIN + WIDTH - mText.measureText(page), baseline, mText);
      }
      mY += CONTENTS_LINE;
    }
  }

  // --- Months and entries ------------------------------------------------------------------------------

  /** The heading of a month, on the same page as the beginning of its first entry. */
  private void drawMonth(int index, @NonNull EntryRow first) {
    ExportText.Month month = mMonths.get(index);
    String name = month.name(mLocale), entries = mWords.entries(month.count);
    float height = layout(name, mHeading, WIDTH).getHeight()
        + layout(entries, mSmall, WIDTH).getHeight() + 2 * LINE_GAP + 12;
    startEntry(first, MONTH_GAP, height);
    mMonthPages[index] = mPageNumber;
    draw(name, mHeading, MARGIN, WIDTH);
    draw(entries, mSmall, MARGIN, WIDTH);
    mY += 12;
  }

  /**
   * Leaves a gap, or begins a page if there is no room for what comes first: the date, title and
   * first two lines never stand alone at the end of a page.
   *
   * @param above height of what is drawn before the entry
   */
  private void startEntry(@NonNull EntryRow row, int gap, float above) {
    if (mY == MARGIN) return;
    ExportText.Entry entry = ExportText.entry(row, mWords, mLocale);
    float needed = 2 * mText.getTextSize() * 1.8f;
    if (!entry.title.isEmpty()) {
      needed += layout(entry.title, mTitle, ENTRY_WIDTH).getHeight() + LINE_GAP;
    }
    if (!entry.line.isEmpty()) {
      needed += layout(entry.line, mSmall, ENTRY_WIDTH - DOT_SPACE).getHeight() + LINE_GAP;
    }
    needed = above + Math.max(needed, DAY_HEIGHT);
    if (mY + gap + needed > BOTTOM && needed < BOTTOM - MARGIN) {
      newPage();
    } else {
      mY += gap;
    }
  }

  private void drawEntry(@NonNull EntryRow row) {
    ExportText.Entry entry = ExportText.entry(row, mWords, mLocale);
    int page = mPageNumber;
    float top = mY;
    drawDay(row);
    if (!entry.title.isEmpty()) draw(entry.title, mTitle, ENTRY_X, ENTRY_WIDTH);
    if (!entry.line.isEmpty()) drawLine(entry);
    if (!entry.text.isEmpty()) {
      int start = 0;
      while (start <= entry.text.length()) {
        int end = entry.text.indexOf('\n', start);
        if (end < 0) end = entry.text.length();
        draw(entry.text.substring(start, end), mText, ENTRY_X, ENTRY_WIDTH);
        start = end + 1;
      }
    }
    if (page == mPageNumber) mY = Math.max(mY, top + DAY_HEIGHT);
  }

  /** The number of the day in the margin, with the weekday below. */
  private void drawDay(@NonNull EntryRow row) {
    if (mPage == null) return;
    Canvas canvas = mPage.getCanvas();
    canvas.drawText(String.format(mLocale, "%d", row.day), MARGIN, mY + 19, mDay);
    if (row.hasRealDate()) {
      canvas.drawText(DateLabels.shortWeekday(row.year, row.month, row.day, mLocale), MARGIN,
          mY + 32, mSmall);
    }
  }

  /** Mood, star and tags, after a dot in the colour of the mood. */
  private void drawLine(@NonNull ExportText.Entry entry) {
    if (entry.mood == 0) {
      draw(entry.line, mSmall, ENTRY_X, ENTRY_WIDTH);
      return;
    }
    StaticLayout layout = layout(entry.line, mSmall, ENTRY_WIDTH - DOT_SPACE);
    float middle = layout.getLineBaseline(0) - mSmall.getTextSize() * 0.33f;
    if (mY + layout.getLineBottom(0) > BOTTOM) newPage(); // so that the dot is beside it
    if (mPage != null) {
      mShape.setStyle(Paint.Style.FILL);
      mShape.setColor(mMoodColours[entry.mood - DiaryEntry.MOOD_MIN]);
      mPage.getCanvas().drawCircle(ENTRY_X + DOT_RADIUS, mY + middle, DOT_RADIUS, mShape);
    }
    draw(entry.line, mSmall, ENTRY_X + DOT_SPACE, ENTRY_WIDTH - DOT_SPACE);
  }

  // --- Text and pages ------------------------------------------------------------------------------------

  /** Draws one paragraph, on as many pages as it needs. */
  private void draw(@NonNull String text, @NonNull TextPaint paint, int x, int width) {
    StaticLayout layout = layout(text, paint, width);
    int count = layout.getLineCount();
    int line = 0;
    while (line < count) {
      int top = layout.getLineTop(line);
      int next = line;
      while (next < count && mY + layout.getLineBottom(next) - top <= BOTTOM) next++;
      if (next == line) {
        if (mY > MARGIN) {
          newPage();
          continue;
        }
        next++; // a line higher than a page; not at these sizes
      }
      if (mPage != null) {
        StaticLayout part = layout;
        if (line > 0 || next < count) {
          // Only these lines. Drawing all of them behind a clip could cut off high letters.
          part = layout(text.substring(layout.getLineStart(line), layout.getLineEnd(next - 1)),
              paint, width, Layout.Alignment.ALIGN_NORMAL,
              layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT
                  ? TextDirectionHeuristics.RTL : TextDirectionHeuristics.LTR);
        }
        draw(part, x, mY);
      }
      mY += layout.getLineBottom(next - 1) - top;
      line = next;
    }
    mY += LINE_GAP;
  }

  private void draw(@NonNull StaticLayout layout, float x, float y) {
    if (mPage == null) return;
    Canvas canvas = mPage.getCanvas();
    canvas.save();
    canvas.translate(x, y);
    layout.draw(canvas);
    canvas.restore();
  }

  private void newPage() {
    finishPage();
    mPageNumber++;
    if (mDocument != null) {
      mPage = mDocument.startPage(
          new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, mPageNumber).create());
    }
    mY = MARGIN;
  }

  private void finishPage() {
    if (mPage == null || mDocument == null) return;
    if (mCover == null || mPageNumber > 1) { // the cover has no footer
      Canvas canvas = mPage.getCanvas();
      String page = mWords.page(mPageNumber, mPages);
      float width = mSmall.measureText(page);
      canvas.drawText(page, MARGIN + WIDTH - width, FOOTER_Y, mSmall);
      CharSequence name = TextUtils.ellipsize(mHead.name.replace('\n', ' '), mSmall,
          WIDTH - width - 24, TextUtils.TruncateAt.END);
      canvas.drawText(name, 0, name.length(), MARGIN, FOOTER_Y, mSmall);
    }
    mDocument.finishPage(mPage);
    mPage = null;
  }

  @NonNull
  private static TextPaint paint(float size, boolean bold, int colour) {
    // Without hinting for a screen, so the letters keep their places at every zoom.
    TextPaint paint = new TextPaint(
        Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
    paint.setColor(colour);
    paint.setTextSize(size);
    paint.setTypeface(Typeface.create(Typeface.SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
    return paint;
  }

  @NonNull
  private static StaticLayout layout(@NonNull String text, @NonNull TextPaint paint, int width) {
    return layout(text, paint, width, Layout.Alignment.ALIGN_NORMAL,
        TextDirectionHeuristics.FIRSTSTRONG_LTR);
  }

  @NonNull
  @SuppressWarnings("deprecation") // the constructor, for Android 5
  private static StaticLayout layout(@NonNull String text, @NonNull TextPaint paint, int width,
                                     @NonNull Layout.Alignment alignment,
                                     @NonNull TextDirectionHeuristic direction) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
      // Always finds the direction itself.
      return new StaticLayout(text, paint, width, alignment, LINE_SPACING, 0, true);
    }
    StaticLayout.Builder builder = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
        .setAlignment(alignment)
        .setLineSpacing(0, LINE_SPACING)
        .setTextDirection(direction);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      builder.setUseLineSpacingFromFallbacks(true); // room for scripts higher than Latin
    }
    return builder.build();
  }
}
