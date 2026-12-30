package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The entries one can swipe through on the reading screen, oldest first, and the one shown.
 * Immutable; {@link EntryPagesViewModel} replaces it when another page is shown or the diary has
 * changed.
 */
final class EntryPages {

  @NonNull final List<UUID> ids;
  /** Position of the entry shown; meaningless when {@link #ids} is empty. */
  final int index;

  private EntryPages(@NonNull List<UUID> ids, int index) {
    this.ids = ids;
    this.index = index;
  }

  /**
   * Works out the pages after the diary was read.
   *
   * @param diary  all entries in reading order (oldest first)
   * @param found  only these, in the order of the diary; null for the whole diary
   * @param current the entry shown until now; always among the pages while it exists. If it is
   *                gone, the closest one of {@code before} that still exists takes its place
   * @param before the pages until now, or null
   * @return empty if there is nothing to show
   */
  @NonNull
  static EntryPages of(@NonNull List<UUID> diary, @Nullable Collection<UUID> found,
                       @NonNull UUID current, @Nullable EntryPages before) {
    List<UUID> ids = diary;
    if (found != null) {
      Set<UUID> wanted = new HashSet<>(found);
      wanted.add(current);
      ids = new ArrayList<>();
      for (UUID id : diary) {
        if (wanted.contains(id)) ids.add(id);
      }
    }
    int index = ids.indexOf(current);
    if (index < 0 && before != null) index = closest(ids, before);
    return index < 0 ? new EntryPages(Collections.<UUID>emptyList(), 0) : new EntryPages(ids, index);
  }

  /** A single page, when the diary couldn't be read. */
  @NonNull
  static EntryPages only(@NonNull UUID id) {
    return new EntryPages(Collections.singletonList(id), 0);
  }

  private static int closest(@NonNull List<UUID> ids, @NonNull EntryPages before) {
    for (int i = before.index + 1; i < before.ids.size(); i++) {
      int index = ids.indexOf(before.ids.get(i));
      if (index >= 0) return index;
    }
    for (int i = Math.min(before.index, before.ids.size()) - 1; i >= 0; i--) {
      int index = ids.indexOf(before.ids.get(i));
      if (index >= 0) return index;
    }
    return -1;
  }

  @NonNull
  EntryPages at(int index) {
    return new EntryPages(ids, index);
  }

  boolean isEmpty() {
    return ids.isEmpty();
  }

  /** The entry {@code steps} after the one shown (before it if negative), or null. */
  @Nullable
  UUID id(int steps) {
    int at = index + steps;
    return at < 0 || at >= ids.size() ? null : ids.get(at);
  }

  boolean isSameAs(@Nullable EntryPages other) {
    return other != null && index == other.index && ids.equals(other.ids);
  }

  /** Ids for the saved state: a fifth of the size of their texts, as there can be thousands. */
  @NonNull
  static long[] pack(@NonNull Collection<UUID> ids) {
    long[] packed = new long[ids.size() * 2];
    int i = 0;
    for (UUID id : ids) {
      packed[i++] = id.getMostSignificantBits();
      packed[i++] = id.getLeastSignificantBits();
    }
    return packed;
  }

  /** Reads {@link #pack}; null stays null. */
  @Nullable
  static List<UUID> unpack(@Nullable long[] packed) {
    if (packed == null) return null;
    List<UUID> ids = new ArrayList<>(packed.length / 2);
    for (int i = 0; i + 1 < packed.length; i += 2) ids.add(new UUID(packed[i], packed[i + 1]));
    return ids;
  }
}
