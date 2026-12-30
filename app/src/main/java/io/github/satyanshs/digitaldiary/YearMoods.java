package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * How many entries each day of a year (or of one month of it) has, and its mood: that of the
 * latest entry of the day that has one. Impossible dates (31 February) are left out, as the
 * calendar has no place for them. Pure Java, tested in {@code YearMoodsTest}.
 */
public final class YearMoods {

  /** A day without a mood. */
  static final int NONE = 0;

  private final int mYear;
  private final int[][] mEntries = new int[12][32];
  private final int[][] mMoods = new int[12][32];

  YearMoods(int year) {
    mYear = year;
  }

  /** @param entries of {@code year}, oldest first */
  @NonNull
  static YearMoods ofYear(int year, @NonNull List<EntryMood> entries) {
    YearMoods moods = new YearMoods(year);
    for (EntryMood entry : entries) moods.add(entry.month, entry.day, entry.mood);
    return moods;
  }

  /** @param entries of one month of {@code year}, oldest first */
  @NonNull
  static YearMoods ofMonth(int year, @NonNull List<EntryPreview> entries) {
    YearMoods moods = new YearMoods(year);
    for (EntryPreview entry : entries) moods.add(entry.month, entry.day, entry.mood);
    return moods;
  }

  /** Adds an entry that is later than those added before. */
  void add(int month, int day, @Nullable Integer mood) {
    if (!CalendarGrid.isValidDate(mYear, month, day)) return;
    mEntries[month][day]++;
    if (mood != null && DiaryEntry.isValidMood(mood)) mMoods[month][day] = mood;
  }

  int entries(int month, int day) {
    return mEntries[month][day];
  }

  /** 1 to 5, or {@link #NONE}. */
  int mood(int month, int day) {
    return mMoods[month][day];
  }

  /** Days of a month with an entry. */
  int daysWritten(int month) {
    int days = 0;
    for (int entries : mEntries[month]) if (entries > 0) days++;
    return days;
  }

  int entries(int month) {
    int sum = 0;
    for (int entries : mEntries[month]) sum += entries;
    return sum;
  }

  /** The mood of most days of a month, the better one if two are equal; {@link #NONE} without any. */
  int usualMood(int month) {
    return usualMood(new int[][]{mMoods[month]});
  }

  /** The same for the whole year. */
  int usualMood() {
    return usualMood(mMoods);
  }

  private static int usualMood(@NonNull int[][] months) {
    int[] days = new int[DiaryEntry.MOOD_MAX + 1];
    for (int[] month : months) {
      for (int mood : month) if (mood != NONE) days[mood]++;
    }
    int usual = NONE;
    for (int mood = DiaryEntry.MOOD_MIN; mood <= DiaryEntry.MOOD_MAX; mood++) {
      if (days[mood] > 0 && days[mood] >= days[usual]) usual = mood;
    }
    return usual;
  }
}
