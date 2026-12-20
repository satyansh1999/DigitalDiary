package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * Room entity for {@code entry_draft} (schema v2): the editor's autosaved, not yet saved state,
 * restored after a crash, a process kill or a lockout.
 *
 * <p><b>One draft per editor target</b>: the primary key {@code draft_key} is
 * {@link #keyFor(UUID, UUID)} = {@code "<folderId>/<entryId>"} for an existing entry, or
 * {@code "<folderId>/new"} for a new entry in that month. Saving a draft for the same target
 * replaces the previous one ({@code INSERT OR REPLACE}), so the table holds at most one row per
 * entry being edited plus one "new entry" row per month.
 *
 * <p>Drafts are private working state: they are not exported in backups, are deleted with their
 * entry/month and by "Delete all data", and should be cleared by the editor once the entry is
 * saved or discarded ({@link DiaryRepository#clearDraft}).
 *
 * <p>Fields are public (a plain holder); use {@link #EntryDraft(UUID, UUID)} so the key matches.
 */
@Entity(tableName = "entry_draft")
public class EntryDraft {

  /** Primary key; always {@link #keyFor(UUID, UUID)} of {@link #folderId} and {@link #entryId}. */
  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "draft_key")
  public String key = "";

  /** Month folder the entry belongs to. */
  @NonNull
  @ColumnInfo(name = "folder_id")
  public UUID folderId = DiaryEntry.FOLDER_GROUP;

  /** Entry being edited, or {@code null} for a new entry. */
  @Nullable
  @ColumnInfo(name = "entry_id")
  public UUID entryId;

  /** Title ({@code desc} of the entry). */
  @Nullable
  @ColumnInfo(name = "title")
  public String title;

  /** Body text. */
  @Nullable
  @ColumnInfo(name = "text")
  public String text;

  /** Four-digit year of the entry date. */
  @ColumnInfo(name = "year")
  public int year;

  /** 0-based month of the entry date (0 = January), as in {@link DiaryEntry#getMonth()}. */
  @ColumnInfo(name = "month")
  public int month;

  /** Day of month, 1-31. */
  @ColumnInfo(name = "day")
  public int day;

  /** Mood 1-5, or {@code null}. */
  @Nullable
  @ColumnInfo(name = "mood")
  public Integer mood;

  /** Star state in the editor. */
  @ColumnInfo(name = "favorite")
  public boolean favorite;

  /** When the draft was last saved, epoch millis (set by {@link DiaryRepository#saveDraft}). */
  @ColumnInfo(name = "updated_at")
  public long updatedAt;

  /** For Room. Prefer {@link #EntryDraft(UUID, UUID)}. */
  public EntryDraft() {}

  /** Creates an empty draft for editing {@code entryId} (or a new entry if null) in {@code folderId}. */
  @Ignore
  public EntryDraft(@NonNull UUID folderId, @Nullable UUID entryId) {
    this.folderId = folderId;
    this.entryId = entryId;
    this.key = keyFor(folderId, entryId);
  }

  /** @return the primary key of the draft for this editor target. */
  @NonNull
  public static String keyFor(@NonNull UUID folderId, @Nullable UUID entryId) {
    return folderId + "/" + (entryId == null ? "new" : entryId.toString());
  }
}
