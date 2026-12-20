package io.github.satyanshs.digitaldiary;

import java.util.Comparator;
import java.util.UUID;

/**
 * Orders {@link DiaryEntry} rows chronologically, oldest first: year, month, day, then (for
 * entries on the same day) {@code created_at}, then id, so the order is stable across undo and
 * import (B10). Rows from before schema v2 have {@code created_at} 0 and fall back to the id.
 *
 * <p>{@link #PREVIEWS} applies the DAO's order to {@link EntryPreview}s
 * ({@link DiaryEntryDAO#DATE_ORDER_ASC}): the same, with {@link EntryPreview#rowId} (insertion
 * order) before the id, so pre-v5 entries on the same day keep the order they were written in.
 * Full {@link DiaryEntry} rows carry no rowid, so for them two pre-v5 entries on the same day are
 * ordered by id; prefer the preview queries, which are already sorted.
 */
public class EntryDateComparator implements Comparator<DiaryEntry> {

    /** The same order for {@link EntryPreview}s. */
    public static final Comparator<EntryPreview> PREVIEWS = (a, b) -> {
        int r = compare(a.year, a.month, a.day, a.createdAt, null,
                b.year, b.month, b.day, b.createdAt, null);
        if (r != 0) return r;
        r = Long.compare(a.rowId, b.rowId);
        if (r != 0) return r;
        return compare(0, 0, 0, 0, a.id, 0, 0, 0, 0, b.id);
    };

    /** @return negative/zero/positive if {@code o1} sorts before/same as/after {@code o2}. */
    @Override
    public int compare(DiaryEntry o1, DiaryEntry o2) {
        return compare(o1.getYear(), o1.getMonth(), o1.getDay(), o1.getCreatedAt(), o1.getId(),
                o2.getYear(), o2.getMonth(), o2.getDay(), o2.getCreatedAt(), o2.getId());
    }

    static int compare(int y1, int m1, int d1, long c1, UUID id1,
                       int y2, int m2, int d2, long c2, UUID id2) {
        int r = Integer.compare(y1, y2);
        if (r != 0) return r;
        r = Integer.compare(m1, m2);
        if (r != 0) return r;
        r = Integer.compare(d1, d2);
        if (r != 0) return r;
        r = Long.compare(c1, c2);
        if (r != 0) return r;
        // Same order as SQLite's "ORDER BY id" on the TEXT column (UUID.compareTo differs).
        String s1 = id1 == null ? "" : id1.toString();
        String s2 = id2 == null ? "" : id2.toString();
        return s1.compareTo(s2);
    }
}
