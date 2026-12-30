package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Embedded;
import androidx.room.Entity;
import androidx.room.RoomWarnings;

/**
 * A deleted entry in {@code trash_table} (schema v3). Deleting moves the row here from
 * {@code diary_table}, so no query on the diary can ever count or show it; restoring moves it
 * back unchanged. Deleted for good {@link #KEEP_MILLIS} after the deletion
 * ({@link DiaryRepository#purgeTrash}).
 */
@SuppressWarnings({RoomWarnings.PRIMARY_KEY_FROM_EMBEDDED_IS_DROPPED,
    RoomWarnings.INDEX_FROM_EMBEDDED_ENTITY_IS_DROPPED})
@Entity(tableName = "trash_table", primaryKeys = {"id"})
public class TrashedEntry {

  /** 30 days. */
  public static final long KEEP_MILLIS = 30L * 24 * 60 * 60 * 1000;

  @NonNull
  @Embedded
  public DiaryEntry entry = new DiaryEntry();

  /** The month it was filed in, to create that month again if it is gone when restoring. */
  @ColumnInfo(name = "folder_year")
  public int folderYear;
  /** 0-based. */
  @ColumnInfo(name = "folder_month")
  public int folderMonth;

  /** Epoch millis. */
  @ColumnInfo(name = "deleted_at")
  public long deletedAt;

  @NonNull
  static TrashedEntry of(@NonNull DiaryEntry entry, int folderYear, int folderMonth, long now) {
    TrashedEntry trashed = new TrashedEntry();
    trashed.entry = entry;
    trashed.folderYear = folderYear;
    trashed.folderMonth = folderMonth;
    trashed.deletedAt = now;
    return trashed;
  }

  /** Whole days until an entry deleted at {@code deletedAt} is gone, 1 on its last day. */
  public static int daysLeft(long deletedAt, long now) {
    long left = deletedAt + KEEP_MILLIS - now;
    long day = 24L * 60 * 60 * 1000;
    return (int) Math.max(0, Math.min(30, (left + day - 1) / day));
  }
}
