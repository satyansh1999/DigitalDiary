package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One row of the home list ({@link HomeAdapter}). {@link #years} groups the months under
 * collapsible year headings. Pure Java, tested in {@code HomeRowTest}.
 */
final class HomeRow {
  /** The Calendar and Statistics cards; {@link #count} = days this month, {@link #streak}. */
  static final int SHORTCUTS = 0;
  /** Unsaved entries; {@link #count} of them. */
  static final int DRAFT = 1;
  static final int LOOK_BACK = 2;
  /** Shown instead of the years while the diary has no month. */
  static final int EMPTY = 3;
  /** A year heading; {@link #count} = its entries. */
  static final int YEAR = 4;
  static final int MONTH = 5;

  final int type;
  /** Text of {@link #DRAFT} and {@link #LOOK_BACK}, and how TalkBack says it. */
  @Nullable final String text;
  @Nullable final String description;
  final int count;
  final int streak;
  final int year;
  /** Year heading: its months are shown. */
  final boolean open;
  /** Year heading: the latest year, which has the "New month" button. */
  final boolean newest;
  @Nullable final FolderSummary month;

  private HomeRow(int type, @Nullable String text, @Nullable String description, int count,
                  int streak, int year, boolean open, boolean newest, @Nullable FolderSummary month) {
    this.type = type;
    this.text = text;
    this.description = description;
    this.count = count;
    this.streak = streak;
    this.year = year;
    this.open = open;
    this.newest = newest;
    this.month = month;
  }

  @NonNull
  static HomeRow shortcuts(int daysThisMonth, int streak) {
    return new HomeRow(SHORTCUTS, null, null, daysThisMonth, streak, 0, false, false, null);
  }

  @NonNull
  static HomeRow draft(@NonNull String text, int drafts) {
    return new HomeRow(DRAFT, text, text, drafts, 0, 0, false, false, null);
  }

  @NonNull
  static HomeRow lookBack(@NonNull String text, @NonNull String description) {
    return new HomeRow(LOOK_BACK, text, description, 0, 0, 0, false, false, null);
  }

  @NonNull
  static HomeRow empty() {
    return new HomeRow(EMPTY, null, null, 0, 0, 0, false, false, null);
  }

  /**
   * The year headings with the months of the open years.
   *
   * @param months  newest first ({@link AppViewModel#getFolderSummaries})
   * @param toggled the years the user opened (true) or closed (false); of the others only the
   *                latest is open
   */
  @NonNull
  static List<HomeRow> years(@NonNull List<FolderSummary> months,
                             @NonNull Map<Integer, Boolean> toggled) {
    List<HomeRow> rows = new ArrayList<>();
    for (int start = 0; start < months.size(); ) {
      int year = months.get(start).folder.getYear();
      int end = start, entries = 0;
      while (end < months.size() && months.get(end).folder.getYear() == year) {
        entries += months.get(end++).entryCount;
      }
      boolean newest = start == 0;
      Boolean chosen = toggled.get(year);
      boolean open = chosen == null ? newest : chosen;
      rows.add(new HomeRow(YEAR, null, null, entries, 0, year, open, newest, null));
      for (int i = start; open && i < end; i++) {
        FolderSummary month = months.get(i);
        rows.add(new HomeRow(MONTH, null, null, month.entryCount, 0, year, false, false, month));
      }
      start = end;
    }
    return rows;
  }

  boolean isSameRow(@NonNull HomeRow other) {
    if (type != other.type) return false;
    if (type == YEAR) return year == other.year;
    return month == null || other.month == null
        || month.folder.getId().equals(other.month.folder.getId());
  }

  boolean hasSameContent(@NonNull HomeRow other) {
    return count == other.count && streak == other.streak && year == other.year
        && open == other.open && newest == other.newest && Objects.equals(text, other.text)
        && Objects.equals(description, other.description)
        && (month == null || other.month == null
            || month.folder.getMonth() == other.month.folder.getMonth());
  }
}
