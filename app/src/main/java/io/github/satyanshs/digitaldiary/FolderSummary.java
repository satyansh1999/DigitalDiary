package io.github.satyanshs.digitaldiary;

import androidx.room.ColumnInfo;
import androidx.room.Embedded;

/**
 * Query result of {@link DiaryEntryDAO#getFolderSummaries}: a month folder row plus the number
 * of day entries in it. Not a table (no schema change); Room fills it from the query's columns.
 */
public class FolderSummary {
  /** The month-folder row itself (its id, month and year). */
  @Embedded
  public DiaryEntry folder;

  /** Number of day entries whose {@code group} is this folder's id. */
  @ColumnInfo(name = "entryCount")
  public int entryCount;
}
