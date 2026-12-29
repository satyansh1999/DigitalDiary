package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Decides when an autosaved {@link EntryDraft} is worth offering back to the user ("Restore
 * unsaved draft?" in {@link DayEditFragment}, the "Unsaved draft" card in {@link DayFragment}).
 * Pure Java, unit-tested on the JVM ({@code DraftPolicyTest}).
 */
public final class DraftPolicy {

  private DraftPolicy() {}

  /**
   * A draft for a <b>new</b> entry is worth offering if it holds anything: a non-blank title or
   * text, a mood or a star.
   */
  public static boolean hasContent(@Nullable EntryDraft draft) {
    if (draft == null) return false;
    return !isBlank(draft.title) || !isBlank(draft.text) || draft.mood != null || draft.favorite
        || !draft.tags.isEmpty();
  }

  /**
   * A draft for an <b>existing</b> entry is worth offering if it was saved after the entry was
   * last saved ({@code updated_at}; 0 = unknown, pre-v5 rows) and differs from it in title, text,
   * date, mood or star.
   */
  public static boolean shouldOfferForEntry(@Nullable EntryDraft draft, @NonNull DiaryEntry entry) {
    if (draft == null) return false;
    if (entry.getUpdatedAt() != 0 && draft.updatedAt <= entry.getUpdatedAt()) return false;
    return !same(draft.title, entry.getDesc())
        || !same(draft.text, entry.getText())
        || draft.year != entry.getYear() || draft.month != entry.getMonth()
        || draft.day != entry.getDay()
        || !same(draft.mood, entry.getMood())
        || draft.favorite != entry.isFavorite()
        || !draft.tags.equals(entry.getTags());
  }

  private static boolean isBlank(@Nullable String s) {
    return s == null || s.trim().isEmpty();
  }

  /** Null and "" are the same text. */
  private static boolean same(@Nullable String a, @Nullable String b) {
    return (a == null ? "" : a).equals(b == null ? "" : b);
  }

  private static boolean same(@Nullable Integer a, @Nullable Integer b) {
    return a == null ? b == null : a.equals(b);
  }
}
