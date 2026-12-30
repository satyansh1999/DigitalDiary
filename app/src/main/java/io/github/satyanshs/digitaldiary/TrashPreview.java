package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;

import java.util.UUID;

/** One row of the trash screen: {@link TrashedEntry} without the whole text. */
public class TrashPreview {
  @NonNull
  @ColumnInfo(name = "id")
  public UUID id = DiaryEntry.FOLDER_GROUP;
  @Nullable
  @ColumnInfo(name = "title")
  public String title;
  /** First {@link EntryPreview#PREVIEW_LENGTH} characters of the text. */
  @Nullable
  @ColumnInfo(name = "preview")
  public String preview;
  @ColumnInfo(name = "year")
  public int year;
  /** 0-based. */
  @ColumnInfo(name = "month")
  public int month;
  @ColumnInfo(name = "day")
  public int day;
  /** Epoch millis; see {@link TrashedEntry#daysLeft}. */
  @ColumnInfo(name = "deleted_at")
  public long deletedAt;
}
