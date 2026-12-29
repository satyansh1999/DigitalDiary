package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A tag of the diary and in how many entries it is (as added tag, #word or both: once). */
public final class TagUse {
  /** The spelling of the latest entry that has it. */
  @NonNull public final String tag;
  public int count;

  private TagUse(@NonNull String tag) {
    this.tag = tag;
  }

  /**
   * The tags of {@code rows}, the most recently used first.
   *
   * @param rows entries in reading order (oldest first)
   */
  @NonNull
  public static List<TagUse> of(@NonNull List<EntryRow> rows) {
    Map<String, TagUse> byKey = new LinkedHashMap<>();
    for (int i = rows.size() - 1; i >= 0; i--) {
      for (String tag : rows.get(i).allTags()) {
        TagUse use = byKey.get(Tags.key(tag));
        if (use == null) byKey.put(Tags.key(tag), use = new TagUse(tag));
        use.count++;
      }
    }
    return new ArrayList<>(byKey.values());
  }
}
