package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.Arrays;

/**
 * Text as search compares it: lower case and without accents, so "cafe" finds "Café" and "ecole"
 * finds "École". Only the accents of U+0300 to U+036F are dropped (Latin, Greek and Cyrillic
 * scripts); the vowel signs of Hindi and other scripts change the word and are kept.
 *
 * <p>Folding can change the length of a text. {@link #offsets} maps every position of
 * {@link #text} back to the original, which is how a match is highlighted there.
 */
public final class TextFold {

  /** The folded text. */
  @NonNull public final String text;
  /** offsets[i] = index in the original of the character that gave text[i]; one extra at the end. */
  private final int[] offsets;

  private TextFold(@NonNull String text, @NonNull int[] offsets) {
    this.text = text;
    this.offsets = offsets;
  }

  /** The position in the original text of position {@code index} (0 to length) in {@link #text}. */
  public int originalIndex(int index) {
    return offsets[index];
  }

  /** Folds {@code original} and remembers where each character came from. */
  @NonNull
  public static TextFold of(@Nullable String original) {
    String s = original == null ? "" : original;
    StringBuilder out = new StringBuilder(s.length());
    int[] map = new int[s.length() + 1];
    int i = 0;
    while (i < s.length()) {
      int cp = s.codePointAt(i);
      int from = out.length();
      append(cp, out);
      if (out.length() >= map.length) map = Arrays.copyOf(map, out.length() * 2 + 1);
      Arrays.fill(map, from, out.length(), i);
      i += Character.charCount(cp);
    }
    map = Arrays.copyOf(map, out.length() + 1);
    map[out.length()] = s.length();
    return new TextFold(out.toString(), map);
  }

  /** Folds {@code original}; use {@link #of} when positions matter. */
  @NonNull
  public static String fold(@Nullable String original) {
    if (original == null) return "";
    StringBuilder out = new StringBuilder(original.length());
    int i = 0;
    while (i < original.length()) {
      int cp = original.codePointAt(i);
      append(cp, out);
      i += Character.charCount(cp);
    }
    return out.toString();
  }

  private static void append(int cp, @NonNull StringBuilder out) {
    if (cp < 0x80) {
      out.append((char) (cp >= 'A' && cp <= 'Z' ? cp + 32 : cp));
      return;
    }
    if (isAccent(cp)) return;
    String parts = Normalizer.normalize(new String(Character.toChars(cp)), Normalizer.Form.NFD);
    for (int i = 0; i < parts.length(); ) {
      int part = parts.codePointAt(i);
      if (!isAccent(part)) out.appendCodePoint(Character.toLowerCase(part));
      i += Character.charCount(part);
    }
  }

  private static boolean isAccent(int cp) {
    return cp >= 0x300 && cp <= 0x36F;
  }
}
