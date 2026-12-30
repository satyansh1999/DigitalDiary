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

import androidx.annotation.NonNull;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Puts the entries of {@link TextExport} on A4 pages, black on white whatever the theme. Android
 * lays out the lines, so Hindi, emoji and right-to-left text look as they do in the app.
 *
 * <p>One paragraph is laid out at a time and lines are never divided between pages, so an entry of
 * any length flows on without a lost or cut line, and only the finished pages stay in memory.
 */
final class ExportPdf {
  // Points, 72 to an inch.
  private static final int PAGE_WIDTH = 595;
  private static final int PAGE_HEIGHT = 842;
  private static final int MARGIN = 56;
  private static final int WIDTH = PAGE_WIDTH - 2 * MARGIN;
  private static final int BOTTOM = PAGE_HEIGHT - 64;
  private static final int PAGE_NUMBER_Y = PAGE_HEIGHT - 32;
  private static final float LINE_SPACING = 1.25f;
  private static final int LINE_GAP = 3;
  private static final int ENTRY_GAP = 14;

  private final PdfDocument mDocument = new PdfDocument();
  private final TextPaint mName = paint(20, true);
  private final TextPaint mDate = paint(10, true);
  private final TextPaint mTitle = paint(14, true);
  private final TextPaint mSmall = paint(10, false);
  private final TextPaint mText = paint(11, false);
  private final Paint mRule = new Paint();
  private PdfDocument.Page mPage;
  private int mPageNumber;
  private float mY;

  private ExportPdf() {
    mRule.setColor(Color.GRAY);
    mRule.setStrokeWidth(0.5f);
  }

  static void write(@NonNull OutputStream out, @NonNull ExportText.Heading heading,
                    @NonNull List<EntryRow> rows, @NonNull ExportText.Words words,
                    @NonNull Locale locale, @NonNull ExportText.Progress progress)
      throws IOException {
    ExportPdf pdf = new ExportPdf();
    try {
      pdf.newPage();
      pdf.draw(heading.name, pdf.mName);
      for (String line : heading.lines) pdf.draw(line, pdf.mSmall);
      for (int i = 0; i < rows.size(); i++) {
        pdf.drawEntry(ExportText.entry(rows.get(i), words, locale));
        progress.onWritten(i + 1);
      }
      pdf.finishPage();
      pdf.mDocument.writeTo(out);
    } finally {
      pdf.finishPage(); // else closing fails and hides what went wrong
      pdf.mDocument.close();
    }
  }

  private void drawEntry(@NonNull ExportText.Entry entry) {
    mY += ENTRY_GAP;
    List<StaticLayout> head = new ArrayList<>();
    head.add(layout(entry.date, mDate));
    if (!entry.title.isEmpty()) head.add(layout(entry.title, mTitle));
    for (String detail : entry.details) head.add(layout(detail, mSmall));
    // Room for the head and two lines of text, so that no date stands alone at the end of a page.
    float needed = ENTRY_GAP + 2 * mText.getTextSize() * 1.6f;
    for (StaticLayout layout : head) needed += layout.getHeight() + LINE_GAP;
    if (mY + needed > BOTTOM && needed < BOTTOM - MARGIN) {
      newPage();
    } else {
      mPage.getCanvas().drawLine(MARGIN, mY, MARGIN + WIDTH, mY, mRule);
      mY += ENTRY_GAP;
    }
    draw(entry.date, mDate);
    if (!entry.title.isEmpty()) draw(entry.title, mTitle);
    for (String detail : entry.details) draw(detail, mSmall);
    if (entry.text.isEmpty()) return;
    mY += LINE_GAP;
    int start = 0;
    while (start <= entry.text.length()) {
      int end = entry.text.indexOf('\n', start);
      if (end < 0) end = entry.text.length();
      draw(entry.text.substring(start, end), mText);
      start = end + 1;
    }
  }

  /** Draws one paragraph, on as many pages as it needs. */
  private void draw(@NonNull String text, @NonNull TextPaint paint) {
    StaticLayout layout = layout(text, paint);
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
      StaticLayout part = layout;
      if (line > 0 || next < count) {
        // Only these lines. Drawing all of them behind a clip could cut off high letters.
        part = layout(text.substring(layout.getLineStart(line), layout.getLineEnd(next - 1)), paint,
            layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT
                ? TextDirectionHeuristics.RTL : TextDirectionHeuristics.LTR);
      }
      Canvas canvas = mPage.getCanvas();
      canvas.save();
      canvas.translate(MARGIN, mY);
      part.draw(canvas);
      canvas.restore();
      mY += layout.getLineBottom(next - 1) - top;
      line = next;
    }
    mY += LINE_GAP;
  }

  private void newPage() {
    finishPage();
    mPageNumber++;
    mPage = mDocument.startPage(
        new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, mPageNumber).create());
    mY = MARGIN;
  }

  private void finishPage() {
    if (mPage == null) return;
    String number = String.valueOf(mPageNumber);
    mPage.getCanvas().drawText(number, (PAGE_WIDTH - mSmall.measureText(number)) / 2,
        PAGE_NUMBER_Y, mSmall);
    mDocument.finishPage(mPage);
    mPage = null;
  }

  @NonNull
  private static TextPaint paint(int size, boolean bold) {
    // Without hinting for a screen, so the letters keep their places at every zoom.
    TextPaint paint = new TextPaint(
        Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
    paint.setColor(Color.BLACK);
    paint.setTextSize(size);
    paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    return paint;
  }

  @NonNull
  private static StaticLayout layout(@NonNull String text, @NonNull TextPaint paint) {
    return layout(text, paint, TextDirectionHeuristics.FIRSTSTRONG_LTR);
  }

  @NonNull
  @SuppressWarnings("deprecation") // the constructor, for Android 5
  private static StaticLayout layout(@NonNull String text, @NonNull TextPaint paint,
                                     @NonNull TextDirectionHeuristic direction) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
      // Always finds the direction itself.
      return new StaticLayout(text, paint, WIDTH, Layout.Alignment.ALIGN_NORMAL, LINE_SPACING, 0, true);
    }
    StaticLayout.Builder builder = StaticLayout.Builder.obtain(text, 0, text.length(), paint, WIDTH)
        .setLineSpacing(0, LINE_SPACING)
        .setTextDirection(direction);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      builder.setUseLineSpacingFromFallbacks(true); // room for scripts higher than Latin
    }
    return builder.build();
  }
}
