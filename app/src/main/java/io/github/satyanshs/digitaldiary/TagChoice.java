package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** One row of the Tags sheet of Search: a tag, how often it is used and whether it is chosen. */
final class TagChoice {

  @NonNull final String tag;
  /** Entries that have it; 0 for a chosen tag that isn't in the diary (any more). */
  final int count;
  final boolean chosen;

  private TagChoice(@NonNull String tag, int count, boolean chosen) {
    this.tag = tag;
    this.count = count;
    this.chosen = chosen;
  }

  /**
   * The rows of the sheet.
   *
   * @param known the tags of the diary, in the order to show them
   * @param typed narrows them to those that contain it, whatever the case or accents
   */
  @NonNull
  static List<TagChoice> list(@NonNull List<TagUse> known, @NonNull SearchFilter filter,
                              @Nullable String typed) {
    List<TagChoice> all = new ArrayList<>();
    List<String> missing = new ArrayList<>(filter.tags);
    for (TagUse use : known) {
      boolean chosen = Tags.contains(filter.tags, use.tag);
      if (chosen) remove(missing, use.tag);
      all.add(new TagChoice(use.tag, use.count, chosen));
    }
    for (int i = 0; i < missing.size(); i++) all.add(i, new TagChoice(missing.get(i), 0, true));

    String clean = Tags.clean(typed);
    if (clean == null) return all;
    String needle = TextFold.fold(clean);
    List<TagChoice> narrowed = new ArrayList<>();
    for (TagChoice choice : all) {
      if (TextFold.fold(choice.tag).contains(needle)) narrowed.add(choice);
    }
    return narrowed;
  }

  /** The filter with {@code tag} added, or removed if it was in it. */
  @NonNull
  static SearchFilter toggle(@NonNull SearchFilter filter, @NonNull String tag) {
    List<String> tags = new ArrayList<>(filter.tags);
    if (!remove(tags, tag)) tags.add(tag);
    // "Entries without tags" can't be combined with a tag.
    return filter.withTags(tags, filter.tagMode == SearchFilter.TagMode.NONE
        ? SearchFilter.TagMode.ANY : filter.tagMode);
  }

  private static boolean remove(@NonNull List<String> tags, @NonNull String tag) {
    for (int i = 0; i < tags.size(); i++) {
      if (Tags.key(tags.get(i)).equals(Tags.key(tag))) {
        tags.remove(i);
        return true;
      }
    }
    return false;
  }
}
