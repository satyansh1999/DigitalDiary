package io.github.satyanshs.digitaldiary;

import java.util.Comparator;

/**
 * Orders {@link DiaryEntry} rows chronologically, oldest first (year, then month, then day).
 *
 * <p>{@link DayFragment} sorts a month's entries with it before showing them (the DAO's entry
 * queries have no {@code ORDER BY}). The home list is sorted by its query instead, newest first
 * (see {@link DiaryEntryDAO#getFolderSummaries}).
 */
public class EntryDateComparator implements Comparator<DiaryEntry> {

    /** @return negative/zero/positive if {@code o1} is earlier than/same day as/later than {@code o2}. */
    @Override
    public int compare(DiaryEntry o1, DiaryEntry o2) {
        int byYear = Integer.compare(o1.getYear(), o2.getYear());
        if (byYear != 0) return byYear;

        int byMonth = Integer.compare(o1.getMonth(), o2.getMonth());
        if (byMonth != 0) return byMonth;

        return Integer.compare(o1.getDay(), o2.getDay());
    }
}
