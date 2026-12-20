package io.github.satyanshs.digitaldiary;

import java.util.Comparator;
import java.util.UUID;

/**
 * Orders {@link DiaryEntry} rows chronologically, oldest first: year, month, day, then (for
 * entries on the same day) {@code created_at}, then id, so the order is stable across undo and
 * import (B10). Rows from before schema v2 have {@code created_at} 0 and fall back to the id.
 *
 * <p>{@link #PREVIEWS} applies the same order to {@link EntryPreview}s; the DAO's preview
 * queries already return this order ({@link DiaryEntryDAO#DATE_ORDER_ASC}).
 */
public class EntryDateComparator implements Comparator<DiaryEntry> {

    /** The same order for {@link EntryPreview}s. */
    public static final Comparator<EntryPreview> PREVIEWS = (a, b) -> compare(
            a.year, a.month, a.day, a.createdAt, a.id, b.year, b.month, b.day, b.createdAt, b.id);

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
