package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * What the home screen looks back on, seen from one day ("today"): entries of the same day in
 * earlier years, entries of the same week in earlier years, and a random entry that is not one of
 * the last ten shown. Pure Java, tested in {@code LookBackTest}.
 *
 * <p>The week is the seven dates from three days before today to three days after it, each moved
 * back by whole years, so it also works across New Year. 29 February counts as 28 February in a
 * year without it.
 */
final class LookBack {

  /** Not looked back on today. */
  static final int NONE = 0;
  /** The same day in an earlier year. */
  static final int THIS_DAY = 1;
  /** The same week in an earlier year, but not the same day. */
  static final int THIS_WEEK = 2;

  /** So many random entries are remembered and not shown again. */
  static final int REMEMBERED = 10;
  private static final int DAYS_EITHER_SIDE = 3;

  private final int mToday;
  /** The seven dates around today as {@link Days#number}. */
  private final int[] mWeek = new int[2 * DAYS_EITHER_SIDE + 1];

  /** @param today as {@link Days#number} */
  LookBack(int today) {
    mToday = today;
    long epochDay = Days.toEpochDay(today);
    for (int i = 0; i < mWeek.length; i++) {
      mWeek[i] = Days.fromEpochDay(epochDay + i - DAYS_EITHER_SIDE);
    }
  }

  /** @return {@link #THIS_DAY}, {@link #THIS_WEEK} or {@link #NONE} for an entry of this date */
  int partOf(int date) {
    if (!Days.isRealDate(date)) return NONE;
    if (isSameDayInEarlierYear(date, mToday)) return THIS_DAY;
    for (int day : mWeek) {
      if (isSameDayInEarlierYear(date, day)) return THIS_WEEK;
    }
    return NONE;
  }

  private static boolean isSameDayInEarlierYear(int date, int day) {
    return Days.year(date) < Days.year(day)
        && dayInYear(date, Days.year(day)) == dayInYear(day, Days.year(date));
  }

  /** Month and day of {@code date} as they are in {@code year}: 29 February may be the 28th. */
  private static int dayInYear(int date, int year) {
    int monthAndDay = date % 10000;
    return monthAndDay == 229 && !CalendarGrid.isLeapYear(year) ? 228 : monthAndDay;
  }

  /**
   * Chooses a random entry that is not one of the last {@link #REMEMBERED} shown. A smaller diary
   * leaves out as many as it can, so that the same entry never comes twice in a row.
   *
   * @param recent the entries shown before, oldest first; deleted ones don't matter
   * @return null for an empty diary
   */
  @Nullable
  static UUID random(@NonNull List<UUID> all, @NonNull List<UUID> recent, @NonNull Random random) {
    if (all.isEmpty()) return null;
    List<UUID> candidates = new ArrayList<>(all);
    int leaveOut = Math.min(REMEMBERED, all.size() - 1);
    for (int i = recent.size() - 1; i >= 0 && leaveOut > 0; i--) {
      if (candidates.remove(recent.get(i))) leaveOut--;
    }
    return candidates.get(random.nextInt(candidates.size()));
  }

  /** @return {@code recent} with {@code shown} as its last entry, at most {@link #REMEMBERED} long */
  @NonNull
  static List<UUID> remember(@NonNull List<UUID> recent, @NonNull UUID shown) {
    List<UUID> result = new ArrayList<>(recent);
    result.remove(shown);
    result.add(shown);
    return new ArrayList<>(result.subList(Math.max(0, result.size() - REMEMBERED), result.size()));
  }
}
