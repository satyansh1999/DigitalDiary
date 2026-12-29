package io.github.satyanshs.digitaldiary;

import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;

/** Query result (not a table): when an entry is and its mood, for the calendar's year view. */
public class EntryMood {
  /** 0-based. */
  @ColumnInfo(name = "month")
  public int month;

  @ColumnInfo(name = "day")
  public int day;

  /** 1-5, or null. */
  @Nullable
  @ColumnInfo(name = "mood")
  public Integer mood;
}
