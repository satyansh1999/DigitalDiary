package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * Room entity for {@code entry_draft} (since schema v2): the editor's autosaved, not yet saved state,
 * restored after a crash, a process kill or a lockout.
 *
 * <p><b>Keys:</b> {@code "entry/<entryId>"} for an existing entry, so it has at most one draft,
 * and {@code "new/<random>"} for a new entry: several new entries can wait unsaved, also for
 * months that don't exist yet. (Before 6.0 the keys were {@code "<folderId>/<entryId>"} and
 * {@code "<folderId>/new"}; such rows still work, because drafts of entries are looked up by
 * {@link #entryId} and those of new entries by date.)
 *
 * <p>Drafts are private working state: they are not exported in backups, are deleted with their
 * entry/month and by "Delete all data", and should be cleared by the editor once the entry is
 * saved or discarded ({@link DiaryRepository#clearDraft}).
 *
 * <p>Fields are public (a plain holder); use {@link #forEntry} or {@link #forNew} so the key matches.
 */
@Entity(tableName = "entry_draft")
public class EntryDraft {

  /** Primary key, see above. */
  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "draft_key")
  public String key = "";

  /** Month folder of an existing entry; FOLDER_GROUP (no month yet) for a new one. */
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

  /** The added tags in the editor, in the stored form of {@link Tags#encode}. */
  @NonNull
  @ColumnInfo(name = "tags", defaultValue = "")
  public String tags = "";

  /** When the draft was last saved, epoch millis (set by {@link DiaryRepository#saveDraft}). */
  @ColumnInfo(name = "updated_at")
  public long updatedAt;

  /** For Room. Prefer {@link #forEntry} and {@link #forNew}. */
  public EntryDraft() {}

  /** An empty draft of an existing entry. */
  @NonNull
  public static EntryDraft forEntry(@NonNull UUID entryId, @NonNull UUID folderId) {
    EntryDraft draft = new EntryDraft();
    draft.key = "entry/" + entryId;
    draft.entryId = entryId;
    draft.folderId = folderId;
    return draft;
  }

  /** An empty draft of a new entry; {@code key} from {@link #newKey} or an older draft. */
  @NonNull
  public static EntryDraft forNew(@NonNull String key) {
    EntryDraft draft = new EntryDraft();
    draft.key = key;
    return draft;
  }

  /** A key for the draft of one more new entry. */
  @NonNull
  public static String newKey() {
    return "new/" + UUID.randomUUID();
  }

  /** The date in the editor as {@link Days#number}. */
  public int date() {
    return Days.number(year, month, day);
  }
}
