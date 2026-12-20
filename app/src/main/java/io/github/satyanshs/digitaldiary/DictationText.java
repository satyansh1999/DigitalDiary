package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

/**
 * Decides how a dictated segment is put into a text field: where it goes, which spaces are added
 * around it and whether its first letter is capitalised. Pure Java (no Android types), so it is
 * unit-tested by {@code DictationTextTest}; {@link DayEditFragment} applies the result with
 * {@code Editable.replace}, so dictated text is ordinary, undoable text.
 *
 * <p>Rules, for a segment inserted at the cursor (a selection is replaced, as typing would):
 * <ul>
 *   <li>The segment is trimmed; a blank segment inserts nothing.</li>
 *   <li>A space is added before it when the character before the cursor is not whitespace.</li>
 *   <li>A space is added after it when the character after the cursor is a letter or digit (the
 *       cursor was inside or right before a word).</li>
 *   <li>Its first letter is capitalised at the start of the field or of a line, and after a
 *       sentence end ({@code . ! ?}, possibly followed by whitespace or closing quotes and
 *       brackets). Otherwise the recogniser's own casing is kept ("I", names).</li>
 *   <li>The cursor ends up right after the segment (before any space added after it), so the
 *       next segment continues the same sentence.</li>
 * </ul>
 */
public final class DictationText {

  private DictationText() {}

  /** Where and what to insert: replace {@code [start, end)} with {@code text}. */
  public static final class Insertion {
    /** Start of the replaced range in the original text. */
    public final int start;
    /** End (exclusive) of the replaced range in the original text. */
    public final int end;
    /** The text to put in place of the range: the segment plus any added spaces. */
    @NonNull
    public final String text;
    /** Cursor position after the replacement, in the new text. */
    public final int cursor;

    Insertion(int start, int end, @NonNull String text, int cursor) {
      this.start = start;
      this.end = end;
      this.text = text;
      this.cursor = cursor;
    }

    /** @return {@code existing} with this insertion applied. */
    @NonNull
    public String applyTo(@NonNull CharSequence existing) {
      String s = existing.toString();
      return s.substring(0, start) + text + s.substring(end);
    }
  }

  /**
   * @param existing  the field's current text
   * @param selStart  selection start (or cursor); clamped into the text, -1 means "at the end"
   * @param selEnd    selection end; equal to {@code selStart} when nothing is selected
   * @param segment   the recognised text
   * @return the insertion; its {@code text} is empty if the segment is blank
   */
  @NonNull
  public static Insertion insert(@NonNull CharSequence existing, int selStart, int selEnd,
                                 @NonNull String segment) {
    int length = existing.length();
    if (selStart < 0 || selStart > length) selStart = length;
    if (selEnd < 0 || selEnd > length) selEnd = selStart;
    int start = Math.min(selStart, selEnd);
    int end = Math.max(selStart, selEnd);

    String trimmed = segment.trim();
    if (trimmed.isEmpty()) return new Insertion(start, end, "", start);

    StringBuilder out = new StringBuilder();
    if (start > 0 && !Character.isWhitespace(existing.charAt(start - 1))) out.append(' ');
    if (startsSentence(existing, start)) trimmed = capitaliseFirst(trimmed);
    out.append(trimmed);
    int cursor = start + out.length();
    if (end < length && Character.isLetterOrDigit(existing.charAt(end))) out.append(' ');
    return new Insertion(start, end, out.toString(), cursor);
  }

  /**
   * @return true if text inserted at {@code pos} begins a sentence: only whitespace before it
   *         on its line, or a sentence end before it.
   */
  static boolean startsSentence(@NonNull CharSequence text, int pos) {
    int i = pos - 1;
    // Skip spaces; a line break means a new paragraph.
    while (i >= 0 && Character.isWhitespace(text.charAt(i))) {
      if (text.charAt(i) == '\n') return true;
      i--;
    }
    if (i < 0) return true;
    // Skip closing quotes and brackets: He said "Hi." | -> new sentence.
    while (i >= 0 && isCloser(text.charAt(i))) i--;
    if (i < 0) return false;
    char c = text.charAt(i);
    return c == '.' || c == '!' || c == '?' || c == '…';
  }

  private static boolean isCloser(char c) {
    return c == '"' || c == '\'' || c == ')' || c == ']' || c == '”' || c == '’';
  }

  @NonNull
  private static String capitaliseFirst(@NonNull String s) {
    int cp = s.codePointAt(0);
    if (!Character.isLowerCase(cp)) return s;
    return new String(Character.toChars(Character.toTitleCase(cp))) + s.substring(Character.charCount(cp));
  }
}
