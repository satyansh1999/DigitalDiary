package io.github.satyanshs.digitaldiary;

import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;

import java.util.UUID;

/**
 * Query result (not a table): a day entry without its full text, for lists (a month's entries,
 * search results, "On this day"). {@link #preview} holds at most the first
 * {@link #PREVIEW_LENGTH} characters of the text, so a huge entry cannot make a list query fail
 * ({@code SQLiteBlobTooBigException}); open the entry by {@link #id} to get the whole text.
 *
 * <p>Filled by Room from the columns of {@link DiaryEntryDAO}'s preview queries.
 */
public class EntryPreview {
  /** Characters of the text kept in {@link #preview} ({@code substr(text, 1, 300)}). */
  public static final int PREVIEW_LENGTH = 300;

  /** Entry id ({@code id}). */
  @ColumnInfo(name = "id")
  public UUID id;

  /** Month folder id ({@code group}). */
  @Nullable
  @ColumnInfo(name = "group")
  public UUID group;

  /** Title ({@code desc}); may be empty. */
  @Nullable
  @ColumnInfo(name = "title")
  public String title;

  /** First {@link #PREVIEW_LENGTH} characters of the text; may be empty. */
  @Nullable
  @ColumnInfo(name = "preview")
  public String preview;

  @ColumnInfo(name = "year")
  public int year;

  /** 0-based month (0 = January). */
  @ColumnInfo(name = "month")
  public int month;

  @ColumnInfo(name = "day")
  public int day;

  @ColumnInfo(name = "favorite")
  public boolean favorite;

  /** 1-5, or null. */
  @Nullable
  @ColumnInfo(name = "mood")
  public Integer mood;

  /** Epoch millis, 0 if unknown. */
  @ColumnInfo(name = "created_at")
  public long createdAt;

  /**
   * SQLite {@code rowid}: insertion order, the same-day tie-break after {@link #createdAt}
   * ({@link DiaryEntryDAO#DATE_ORDER_ASC}). Only meaningful for comparing previews of the same
   * database; 0 if not set.
   */
  @ColumnInfo(name = "row_id")
  public long rowId;
}
