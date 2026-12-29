package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.UUID;

/**
 * What "Write" opens for a day ({@link DiaryRepository#findWriteTarget}): the unsaved new entry of
 * that day if there is one, else the day's latest entry, else an empty new entry.
 */
public final class WriteTarget {
  /** The date as {@link Days#number}. */
  public final int date;
  /** The entry to open, or null for a new one. */
  @Nullable public final UUID entryId;
  /** The draft of the new entry to continue ({@link EntryDraft#key}), or null. */
  @Nullable public final String draftKey;

  WriteTarget(int date, @Nullable UUID entryId, @Nullable String draftKey) {
    this.date = date;
    this.entryId = entryId;
    this.draftKey = draftKey;
  }

  /** The arguments of the editor ({@code dayEditFragment}); a draft is restored without asking. */
  @NonNull
  public android.os.Bundle editorArgs() {
    return new DayEditFragmentArgs.Builder().setEntryId(entryId).setDraftKey(draftKey)
        .setDate(entryId == null ? date : 0).setRestoreDraft(true).build().toBundle();
  }
}
