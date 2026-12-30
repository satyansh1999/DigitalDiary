package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Finds entries by text and filter in the loaded diary ({@link DiaryRepository#getRows}). */
public final class EntrySearch {

  /** How many entries Search shows before anything is typed or filtered. */
  public static final int LATEST_COUNT = 20;

  private EntrySearch() {}

  /**
   * The matching entries, latest first. With neither text nor filter: the latest
   * {@link #LATEST_COUNT} entries.
   *
   * @param rows entries in reading order (oldest first)
   */
  @NonNull
  public static List<EntryRow> find(@NonNull List<EntryRow> rows, @Nullable String query,
                                    @NonNull SearchFilter filter) {
    String needle = TextFold.fold(query).trim();
    boolean idle = needle.isEmpty() && filter.isEmpty();
    List<EntryRow> found = new ArrayList<>();
    for (int i = rows.size() - 1; i >= 0; i--) {
      if (idle && found.size() == LATEST_COUNT) break;
      EntryRow row = rows.get(i);
      if (filter.matches(row) && (needle.isEmpty() || row.foldedTitle().contains(needle)
          || row.foldedText().contains(needle))) {
        found.add(row);
      }
    }
    return found;
  }
}
