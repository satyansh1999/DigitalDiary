package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which words are in which entries, so that Statistics can count them for one period after the
 * other without reading the diary again. A word counts once per entry. Words are folded
 * ({@link TextFold}), exactly as {@link SearchFilter#word} looks for them. Common words
 * ({@link CommonWords}), numbers and words of one letter are left out.
 */
final class WordIndex {

  private final List<EntryRow> mRows;
  /** For each row the numbers of its words, each once. */
  private final int[][] mWordsOfRow;
  private final List<String> mWords = new ArrayList<>();

  /** Reads every text; takes a while, so not on the main thread. */
  WordIndex(@NonNull List<EntryRow> rows) {
    mRows = rows;
    mWordsOfRow = new int[rows.size()][];
    Map<String, Integer> numbers = new HashMap<>();
    int[] lastRow = new int[256]; // of each word, so that it counts once per entry
    Arrays.fill(lastRow, -1);
    for (int row = 0; row < rows.size(); row++) {
      List<String> words = WordCount.words(rows.get(row).foldedText());
      int[] found = new int[words.size()];
      int count = 0;
      for (String word : words) {
        Integer number = numbers.get(word);
        if (number == null) {
          number = isCounted(word) ? mWords.size() : -1;
          numbers.put(word, number);
          if (number >= 0) mWords.add(word);
        }
        if (number < 0) continue;
        if (number >= lastRow.length) {
          int size = lastRow.length;
          lastRow = Arrays.copyOf(lastRow, size * 2);
          Arrays.fill(lastRow, size, size * 2, -1);
        }
        if (lastRow[number] == row) continue;
        lastRow[number] = row;
        found[count++] = number;
      }
      mWordsOfRow[row] = Arrays.copyOf(found, count);
    }
  }

  static boolean isCounted(@NonNull String word) {
    if (word.codePointCount(0, word.length()) < 2) return false;
    boolean letter = false;
    for (int i = 0; i < word.length() && !letter; i += Character.charCount(word.codePointAt(i))) {
      letter = Character.isLetter(word.codePointAt(i));
    }
    return letter && !CommonWords.contains(word);
  }

  int size() {
    return mWords.size();
  }

  @NonNull
  String word(int number) {
    return mWords.get(number);
  }

  /** For each word, in how many entries of these dates it is. */
  @NonNull
  int[] count(int from, int to) {
    int[] counts = new int[mWords.size()];
    for (int row = 0; row < mRows.size(); row++) {
      int date = mRows.get(row).date();
      if (date < from || date > to) continue;
      for (int word : mWordsOfRow[row]) counts[word]++;
    }
    return counts;
  }

  /** The word with its accents, as the latest entry of these dates has it ("café" for "cafe"). */
  @NonNull
  String spelling(int number, int from, int to) {
    String folded = mWords.get(number);
    for (int row = mRows.size() - 1; row >= 0; row--) {
      EntryRow entry = mRows.get(row);
      if (entry.date() < from || entry.date() > to || !has(row, number)) continue;
      List<String> original = WordCount.words(entry.text);
      int place = WordCount.words(entry.foldedText()).indexOf(folded);
      if (place >= 0 && place < original.size()) {
        String word = original.get(place).toLowerCase(Locale.ROOT);
        if (TextFold.fold(word).equals(folded)) return word;
      }
      return folded;
    }
    return folded;
  }

  private boolean has(int row, int number) {
    for (int word : mWordsOfRow[row]) if (word == number) return true;
    return false;
  }
}
