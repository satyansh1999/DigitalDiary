package io.github.satyanshs.digitaldiary;

import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;

/**
 * Query result (not a table): one row per day entry with only what statistics need (dates,
 * mood, sizes), from {@link DiaryEntryDAO#statsRows}. No entry text is loaded.
 */
public class EntryStat {
  @ColumnInfo(name = "id")
  public java.util.UUID id;
  @ColumnInfo(name = "year")
  public int year;

  /** 0-based month (0 = January). */
  @ColumnInfo(name = "month")
  public int month;

  @ColumnInfo(name = "day")
  public int day;

  /** 1-5, or null. */
  @Nullable
  @ColumnInfo(name = "mood")
  public Integer mood;

  /** {@code length(text)}: characters in the body (0 for an empty or null text). */
  @ColumnInfo(name = "char_count")
  public int charCount;

  /**
   * Approximate word count computed in SQL: the number of spaces and line breaks in the trimmed
   * text plus one (0 for blank text). Runs of several spaces count extra words; good enough for
   * totals and averages. Use {@code DiaryEntry} text for an exact count of one entry.
   */
  @ColumnInfo(name = "word_count")
  public int wordCount;

  @ColumnInfo(name = "favorite")
  public boolean favorite;

  /** Epoch millis, 0 if unknown. */
  @ColumnInfo(name = "created_at")
  public long createdAt;
}
