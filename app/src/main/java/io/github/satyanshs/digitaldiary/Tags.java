package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The rules for tags. An entry has two kinds that count the same everywhere: the tags added with
 * the "Tags" button (stored in the entry, may contain spaces) and the #words in its title and
 * text ({@link HashtagParser}). Tagging never changes the text.
 *
 * <p>Tags are compared with {@link #key}: "Travel" and "#travel" are one tag, "café" and "cafe"
 * are two. Stored tags are separated by line breaks, which a tag can't contain.
 */
public final class Tags {

  public static final int MAX_LENGTH = 50;
  private static final String SEPARATOR = "\n";

  private Tags() {}

  /** The tag as typed, without a leading #, with single spaces; null when nothing is left. */
  @Nullable
  public static String clean(@Nullable String typed) {
    if (typed == null) return null;
    String tag = typed.replaceAll("[\\s\\u00A0]+", " ").trim();
    while (tag.startsWith("#")) tag = tag.substring(1).trim();
    if (tag.length() > MAX_LENGTH) {
      int end = Character.isHighSurrogate(tag.charAt(MAX_LENGTH - 1)) ? MAX_LENGTH - 1 : MAX_LENGTH;
      tag = tag.substring(0, end).trim();
    }
    return tag.isEmpty() ? null : tag;
  }

  /** What two spellings of the same tag have in common. */
  @NonNull
  public static String key(@NonNull String tag) {
    return Normalizer.normalize(tag, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
  }

  /** The stored form of a list of tags; cleaned, each tag once. */
  @NonNull
  public static String encode(@NonNull Collection<String> tags) {
    StringBuilder out = new StringBuilder();
    for (String tag : distinct(tags)) {
      if (out.length() > 0) out.append(SEPARATOR);
      out.append(tag);
    }
    return out.toString();
  }

  /** The tags of a stored form; never null. */
  @NonNull
  public static List<String> decode(@Nullable String stored) {
    if (stored == null || stored.isEmpty()) return new ArrayList<>();
    return distinct(Arrays.asList(stored.split("[\\r\\n]+")));
  }

  /** Cleans every tag and keeps the first spelling of each. */
  @NonNull
  public static List<String> distinct(@NonNull Collection<String> tags) {
    Map<String, String> byKey = new LinkedHashMap<>();
    for (String tag : tags) {
      String clean = clean(tag);
      if (clean != null && !byKey.containsKey(key(clean))) byKey.put(key(clean), clean);
    }
    return new ArrayList<>(byKey.values());
  }

  /** All tags of an entry: the added ones first, then the #words that are not among them. */
  @NonNull
  public static List<String> of(@Nullable String storedTags, @Nullable String title,
                                @Nullable String text) {
    List<String> all = decode(storedTags);
    all.addAll(HashtagParser.parse(title));
    all.addAll(HashtagParser.parse(text));
    return distinct(all);
  }

  @NonNull
  public static List<String> of(@NonNull DiaryEntry entry) {
    return of(entry.getTags(), entry.getDesc(), entry.getText());
  }

  /** Whether {@code tags} has {@code tag} in any spelling. */
  public static boolean contains(@NonNull Collection<String> tags, @NonNull String tag) {
    String key = key(tag);
    for (String other : tags) {
      if (key(other).equals(key)) return true;
    }
    return false;
  }
}
