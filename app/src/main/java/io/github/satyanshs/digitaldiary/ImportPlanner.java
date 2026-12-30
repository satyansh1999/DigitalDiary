package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Decides which rows of a parsed backup are written to the database, and into which month
 * folders (pure Java; covered by {@code ImportPlannerTest}). Used by
 * {@link DiaryRepository#importEntries} inside its transaction.
 *
 * <p>Rules:
 * <ul>
 *   <li><b>Already present (by id):</b> a row whose id is already in the database is not written
 *       (existing data is never overwritten) and counts as "already present". An incoming month
 *       folder whose id exists as a folder keeps receiving its incoming entries.</li>
 *   <li><b>Months are merged (B3):</b> an incoming month folder for a month/year the diary already
 *       has is not created; its entries are moved ({@code group} re-pointed) into the existing
 *       folder. Two incoming folders for the same month (a file exported after the old duplicate
 *       bug) are merged the same way. If the database itself already has several folders for one
 *       month, the one with the smallest id text is used.</li>
 *   <li><b>Orphans (B6):</b> an entry whose folder is neither in the file nor in the database (or
 *       whose {@code group} is not a folder, e.g. an empty group repaired by
 *       {@link DiaryBackup#parseRow}) goes into the folder of its own month/year, which is created
 *       if needed, so it is visible.</li>
 * </ul>
 * Written rows keep their order from the file (folders first), so entries on the same day without
 * a {@code created_at} keep their order (the DAO's tie-break is the insertion order, rowid).
 */
final class ImportPlanner {

  /** What to insert and what to tell the user. */
  static final class Plan {
    /** Rows to insert, folders first, in file order; none of their ids exists yet. */
    @NonNull final List<DiaryEntry> rows;
    /** Day entries that will be added. */
    final int entriesAdded;
    /** Day entries skipped because their id already exists. */
    final int entriesPresent;
    /**
     * Incoming month folders folded into a folder for the same month (existing or earlier in the
     * file) that receive at least one added entry. A re-import that adds nothing merges nothing.
     */
    final int monthsMerged;
    /** Month folders created: from the file, plus new ones for orphaned entries. */
    final int monthsCreated;

    Plan(@NonNull List<DiaryEntry> rows, int entriesAdded, int entriesPresent, int monthsMerged,
         int monthsCreated) {
      this.rows = rows;
      this.entriesAdded = entriesAdded;
      this.entriesPresent = entriesPresent;
      this.monthsMerged = monthsMerged;
      this.monthsCreated = monthsCreated;
    }
  }

  private ImportPlanner() {}

  /**
   * @param incoming        parsed backup rows (folders and entries, any order); not modified,
   *                        rows that are written are copies
   * @param existingFolders the month folders already in the database
   * @param existingIds     the ids of every row already in the database
   * @param now             epoch millis for the timestamps of folders created for orphans
   */
  @NonNull
  static Plan plan(@NonNull List<DiaryEntry> incoming,
                   @NonNull Collection<DiaryEntry> existingFolders,
                   @NonNull Set<UUID> existingIds, long now) {
    // Month key -> folder id that receives that month's entries.
    Map<Integer, UUID> folderForMonth = new HashMap<>();
    // Folder ids (existing or incoming) that entries may point at, mapped to their final folder.
    Map<UUID, UUID> target = new HashMap<>();

    // Existing folders, smallest id text first, so the choice among existing duplicates is stable.
    List<DiaryEntry> sortedExisting = new ArrayList<>(existingFolders);
    java.util.Collections.sort(sortedExisting,
        (a, b) -> a.getId().toString().compareTo(b.getId().toString()));
    for (DiaryEntry f : sortedExisting) {
      Integer key = monthKey(f);
      if (!folderForMonth.containsKey(key)) folderForMonth.put(key, f.getId());
      target.put(f.getId(), f.getId());
    }

    List<DiaryEntry> folderRows = new ArrayList<>();
    List<DiaryEntry> entryRows = new ArrayList<>();
    // Parallel to entryRows: the entry's group as it was in the file.
    List<UUID> entryOriginalGroups = new ArrayList<>();
    // Incoming folder ids folded into another folder; counted only if an entry lands through them.
    Set<UUID> mergedFolderIds = new HashSet<>();
    int created = 0;

    for (DiaryEntry f : incoming) {
      if (!f.isFolder()) continue;
      UUID id = f.getId();
      if (target.containsKey(id)) continue; // the same folder is already in the database
      if (existingIds.contains(id)) {
        // The id is taken by a row that is not a folder: never overwrite it; merge by month.
        UUID into = folderForMonth.get(monthKey(f));
        if (into == null) {
          DiaryEntry copy = newFolder(f.getYear(), f.getMonth(), now);
          folderRows.add(copy);
          folderForMonth.put(monthKey(f), copy.getId());
          into = copy.getId();
          created++;
        } else {
          mergedFolderIds.add(id);
        }
        target.put(id, into);
        continue;
      }
      UUID into = folderForMonth.get(monthKey(f));
      if (into != null) {
        target.put(id, into);
        mergedFolderIds.add(id);
      } else {
        folderRows.add(copyOf(f));
        folderForMonth.put(monthKey(f), id);
        target.put(id, id);
        created++;
      }
    }

    int added = 0;
    int present = 0;
    for (DiaryEntry e : incoming) {
      if (e.isFolder()) continue;
      if (existingIds.contains(e.getId())) {
        present++;
        continue;
      }
      UUID into = e.getGroup() == null ? null : target.get(e.getGroup());
      if (into == null) {
        // Orphan: its folder is nowhere. Use (or create) the folder of the entry's own month.
        Integer key = monthKey(e);
        into = folderForMonth.get(key);
        if (into == null) {
          DiaryEntry folder = newFolder(e.getYear(), e.getMonth(), now);
          folderRows.add(folder);
          folderForMonth.put(key, folder.getId());
          into = folder.getId();
          created++;
        }
      }
      DiaryEntry copy = copyOf(e);
      copy.setGroup(into);
      entryRows.add(copy);
      entryOriginalGroups.add(e.getGroup());
      added++;
    }

    // Two incoming entries with the same id: the database keeps the first; count the rest as present.
    Set<UUID> seen = new HashSet<>();
    Set<UUID> mergedAndUsed = new HashSet<>();
    List<DiaryEntry> uniqueEntries = new ArrayList<>(entryRows.size());
    for (int i = 0; i < entryRows.size(); i++) {
      DiaryEntry e = entryRows.get(i);
      if (seen.add(e.getId())) {
        uniqueEntries.add(e);
        UUID original = entryOriginalGroups.get(i);
        if (original != null && mergedFolderIds.contains(original)) mergedAndUsed.add(original);
      } else {
        added--;
        present++;
      }
    }

    List<DiaryEntry> rows = new ArrayList<>(folderRows.size() + uniqueEntries.size());
    rows.addAll(folderRows);
    rows.addAll(uniqueEntries);
    return new Plan(rows, added, present, mergedAndUsed.size(), created);
  }

  private static Integer monthKey(DiaryEntry row) {
    return row.getYear() * 12 + row.getMonth();
  }

  static DiaryEntry newFolder(int year, int month, long now) {
    DiaryEntry folder = new DiaryEntry(); // random id, group = FOLDER_GROUP, day 1
    folder.setYear(year);
    folder.setMonth(month);
    folder.setCreatedAt(now);
    folder.setUpdatedAt(now);
    return folder;
  }

  private static DiaryEntry copyOf(DiaryEntry e) {
    DiaryEntry c = new DiaryEntry();
    c.setId(e.getId());
    c.setGroup(e.getGroup());
    c.setDesc(e.getDesc());
    c.setText(e.getText());
    c.setDay(e.getDay());
    c.setMonth(e.getMonth());
    c.setYear(e.getYear());
    c.setCreatedAt(e.getCreatedAt());
    c.setUpdatedAt(e.getUpdatedAt());
    c.setFavorite(e.isFavorite());
    c.setMood(e.getMood());
    c.setTags(e.getTags());
    return c;
  }
}
