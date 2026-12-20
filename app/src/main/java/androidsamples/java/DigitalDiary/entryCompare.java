package androidsamples.java.DigitalDiary;

import java.util.Comparator;
import java.util.HashMap;

/**
 * Orders {@link DiaryEntry} rows chronologically, oldest first (year, then month, then day).
 *
 * <p>The DAO queries have no {@code ORDER BY}, so the RecyclerView adapters in
 * {@link MonthFragment} and {@link DayFragment} sort the lists Room delivers with this
 * comparator before displaying them.
 */
// NOTE: class name breaks Java naming conventions (should be EntryComparator); kept as-is.
public class entryCompare implements Comparator<DiaryEntry> {
    // NOTE: unused field.
    HashMap<String,Integer> month = new HashMap<>();

    /** @return negative/zero/positive if {@code o1} is earlier than/same day as/later than {@code o2}. */
    @Override
    public int compare(DiaryEntry o1, DiaryEntry o2) {
        int a2 = o1.getYear();
        int b2 = o2.getYear();
        if(a2 != b2) return a2 - b2;

        int a1 = o1.getMonth();
        int b1 = o2.getMonth();
        if(a1 != b1) return a1 - b1;

        int a = o1.getDay();
        int b = o2.getDay();
        return a - b;
    }
}