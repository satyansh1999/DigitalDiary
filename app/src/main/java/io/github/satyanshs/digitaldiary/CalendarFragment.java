package io.github.satyanshs.digitaldiary;

import androidx.fragment.app.Fragment;

/**
 * Calendar screen (nav destination {@code calendarFragment}). <b>Stub</b> from v5 phase 0; WP-C
 * (Discover) replaces it.
 *
 * <p>Nav contract: arguments {@code year} and {@code month} (int, 0-based month; default -1 =
 * the current month); actions {@code viewEntryAction} &rarr; {@code dayViewFragment(entryId)},
 * {@code openMonthAction} &rarr; {@code dayFragment(folderId)} and {@code addEntryAction} &rarr;
 * {@code dayEditFragment(folderId, entryId = null, day)}. Data:
 * {@link AppViewModel#entryDaysInMonth(int, int)}.
 */
public class CalendarFragment extends Fragment {
  public CalendarFragment() {
    super(R.layout.fragment_calendar);
  }
}
