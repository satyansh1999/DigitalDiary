package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * The words that belong to a period: clearly more common in its entries than in the rest of the
 * diary. If the period is the whole diary there is no rest, so these are the most used words.
 *
 * <p>A word's share here is (entries with it + 0.5) / (entries + 1), and the same for the rest;
 * the added half keeps a word that the rest doesn't have from being infinitely more common. It
 * counts from {@link #MIN_WITH_WORD} entries here and {@link #MIN_RATIO} times the share of the
 * rest. The order is by entries here × ln(ratio), so that a word of many entries comes before one
 * that is rarer but only here.
 */
public final class PeriodWords {

  static final int MIN_ENTRIES_HERE = 5;
  static final int MIN_ENTRIES_IN_ALL = 20;
  static final int MIN_WITH_WORD = 3;
  static final double MIN_RATIO = 2;
  static final int MAX_WORDS = 12;

  public enum Kind { TOO_FEW_ENTRIES, OF_THIS_PERIOD, MOST_USED }

  /** One word and in how many entries of the period it is. */
  public static final class Word {
    /** Folded, for {@link SearchFilter#withWord} and for hiding it. */
    @NonNull public final String word;
    /** With its accents, for showing it. */
    @NonNull public final String spelling;
    public final int entries;

    private Word(@NonNull String word, @NonNull String spelling, int entries) {
      this.word = word;
      this.spelling = spelling;
      this.entries = entries;
    }
  }

  private static final class Candidate {
    final int number;
    final int entries;
    final double score;

    Candidate(int number, int entries, double score) {
      this.number = number;
      this.entries = entries;
      this.score = score;
    }
  }

  @NonNull public final Kind kind;
  @NonNull public final List<Word> words;

  private PeriodWords(@NonNull Kind kind, @NonNull List<Word> words) {
    this.kind = kind;
    this.words = words;
  }

  /**
   * @param from         first and last date of the period, {@link Days#number}
   * @param entriesHere  entries of the period
   * @param entriesInAll entries of the diary up to {@code today}
   * @param hidden       folded words that the user doesn't want to see
   */
  @NonNull
  static PeriodWords find(@NonNull WordIndex index, int from, int to, int today, int entriesHere,
                          int entriesInAll, @NonNull Set<String> hidden) {
    int rest = entriesInAll - entriesHere;
    if (entriesHere < MIN_ENTRIES_HERE || entriesInAll < MIN_ENTRIES_IN_ALL) {
      return new PeriodWords(Kind.TOO_FEW_ENTRIES, Collections.<Word>emptyList());
    }
    int[] here = index.count(from, to);
    int[] all = rest == 0 ? here : index.count(0, today);
    List<Candidate> candidates = new ArrayList<>();
    for (int word = 0; word < here.length; word++) {
      if (here[word] < MIN_WITH_WORD || hidden.contains(index.word(word))) continue;
      double score = here[word];
      if (rest > 0) {
        double ratio = ratio(here[word], entriesHere, all[word] - here[word], rest);
        if (ratio < MIN_RATIO) continue;
        score *= Math.log(ratio);
      }
      candidates.add(new Candidate(word, here[word], score));
    }
    Collections.sort(candidates, (a, b) -> {
      int r = Double.compare(b.score, a.score);
      if (r == 0) r = Integer.compare(b.entries, a.entries);
      return r != 0 ? r : index.word(a.number).compareTo(index.word(b.number));
    });
    List<Word> words = new ArrayList<>();
    for (Candidate c : candidates.subList(0, Math.min(MAX_WORDS, candidates.size()))) {
      words.add(new Word(index.word(c.number), index.spelling(c.number, from, to), c.entries));
    }
    return new PeriodWords(rest == 0 ? Kind.MOST_USED : Kind.OF_THIS_PERIOD, words);
  }

  /** How many times more common a word is here than in the rest. */
  static double ratio(int withWordHere, int entriesHere, int withWordInRest, int entriesInRest) {
    double here = (withWordHere + 0.5) / (entriesHere + 1);
    double rest = (withWordInRest + 0.5) / (entriesInRest + 1);
    return here / rest;
  }
}
