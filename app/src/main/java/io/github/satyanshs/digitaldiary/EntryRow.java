package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Ignore;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One entry with its whole text, as Search and Statistics read the diary: both load every entry
 * once and then filter and count in memory, because SQLite can't ignore accents or find #words.
 *
 * <p>The derived values (tags, folded text, word count) are worked out on first use and kept.
 * Rows are shared between threads; working one out twice is harmless.
 */
public class EntryRow {

  @NonNull
  @ColumnInfo(name = "id")
  public UUID id = DiaryEntry.FOLDER_GROUP;
  @Nullable
  @ColumnInfo(name = "title")
  public String title;
  @Nullable
  @ColumnInfo(name = "text")
  public String text;
  @ColumnInfo(name = "year")
  public int year;
  /** 0-based. */
  @ColumnInfo(name = "month")
  public int month;
  @ColumnInfo(name = "day")
  public int day;
  @ColumnInfo(name = "favorite")
  public boolean favorite;
  @Nullable
  @ColumnInfo(name = "mood")
  public Integer mood;
  /** The added tags in their stored form ({@link Tags}); use {@link #allTags()}. */
  @NonNull
  @ColumnInfo(name = "tags")
  public String tags = "";
  @ColumnInfo(name = "created_at")
  public long createdAt;
  @ColumnInfo(name = "row_id")
  public long rowId;
  /** The month it is listed in, which for old entries need not be the month of its date. */
  @Nullable
  @ColumnInfo(name = "folder")
  public UUID folder;

  @Ignore @Nullable private volatile List<String> mAllTags;
  @Ignore @Nullable private volatile Set<String> mTagKeys;
  @Ignore @Nullable private volatile String mFoldedTitle;
  @Ignore @Nullable private volatile String mFoldedText;
  @Ignore private volatile int mWords = -1;

  /** The entry's date as {@link Days#number}. */
  public int date() {
    return Days.number(year, month, day);
  }

  /** False for impossible dates such as 31 February, which old versions could store. */
  public boolean hasRealDate() {
    return CalendarGrid.isValidDate(year, month, day);
  }

  /** Added tags and #words, each once. */
  @NonNull
  public List<String> allTags() {
    List<String> all = mAllTags;
    if (all == null) mAllTags = all = Tags.of(tags, title, text);
    return all;
  }

  /** {@link Tags#key} of every tag. */
  @NonNull
  public Set<String> tagKeys() {
    Set<String> keys = mTagKeys;
    if (keys == null) {
      keys = new HashSet<>();
      for (String tag : allTags()) keys.add(Tags.key(tag));
      mTagKeys = keys;
    }
    return keys;
  }

  @NonNull
  public String foldedTitle() {
    String folded = mFoldedTitle;
    if (folded == null) mFoldedTitle = folded = TextFold.fold(title);
    return folded;
  }

  @NonNull
  public String foldedText() {
    String folded = mFoldedText;
    if (folded == null) mFoldedText = folded = TextFold.fold(text);
    return folded;
  }

  /** Words of the text (not the title), counted as the entry screen counts them. */
  public int words() {
    int words = mWords;
    if (words < 0) mWords = words = WordCount.count(text);
    return words;
  }
}
