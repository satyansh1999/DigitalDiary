package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Days in a row, all with an entry (a streak) or all without (a silence). A run that goes on
 * outside the period is cut at its edges and remembers how long it is in full.
 */
public final class DayRun {

  /** No such day in the period. */
  static final DayRun NONE = new DayRun(0, -1, 0, -1);

  /** First and last day inside the period, as epoch days. */
  final long from;
  final long to;
  /** First and last day of the run in full. */
  final long wholeFrom;
  final long wholeTo;

  private DayRun(long from, long to, long wholeFrom, long wholeTo) {
    this.from = from;
    this.to = to;
    this.wholeFrom = wholeFrom;
    this.wholeTo = wholeTo;
  }

  /** Days inside the period. */
  public int days() {
    return (int) (to - from + 1);
  }

  /** Days in full, also outside the period. */
  public int wholeDays() {
    return (int) (wholeTo - wholeFrom + 1);
  }

  public boolean isCut() {
    return wholeDays() > days();
  }

  /** The runs of consecutive days in {@code days}, which are sorted and each there once. */
  @NonNull
  static List<DayRun> written(@NonNull long[] days) {
    List<DayRun> runs = new ArrayList<>();
    int start = 0;
    for (int i = 0; i < days.length; i++) {
      if (i + 1 < days.length && days[i + 1] == days[i] + 1) continue;
      runs.add(new DayRun(days[start], days[i], days[start], days[i]));
      start = i + 1;
    }
    return runs;
  }

  /** The runs of days that are missing in {@code days}, from its first day to {@code today}. */
  @NonNull
  static List<DayRun> silent(@NonNull long[] days, long today) {
    List<DayRun> runs = new ArrayList<>();
    for (int i = 0; i < days.length; i++) {
      long from = days[i] + 1;
      long to = i + 1 < days.length ? days[i + 1] - 1 : today;
      if (from <= to) runs.add(new DayRun(from, to, from, to));
    }
    return runs;
  }

  /** The run with the most days from {@code first} to {@code last}; the earliest of equal ones. */
  @NonNull
  static DayRun longest(@NonNull List<DayRun> runs, long first, long last) {
    DayRun longest = NONE;
    for (DayRun run : runs) {
      DayRun cut = new DayRun(Math.max(run.from, first), Math.min(run.to, last), run.from, run.to);
      if (cut.days() > longest.days()) longest = cut;
    }
    return longest;
  }
}
