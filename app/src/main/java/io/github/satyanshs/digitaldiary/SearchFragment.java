package io.github.satyanshs.digitaldiary;

import androidx.fragment.app.Fragment;

/**
 * Search screen (nav destination {@code searchFragment}). <b>Stub</b> from v5 phase 0; WP-C
 * (Discover) replaces it.
 *
 * <p>Nav contract: argument {@code query} (String, nullable, default null: text to search for
 * initially, e.g. a tapped {@code #hashtag}); action {@code viewEntryAction} &rarr;
 * {@code dayViewFragment(entryId)}. Data: {@link AppViewModel#search(String, SearchFilter)}.
 */
public class SearchFragment extends Fragment {
  public SearchFragment() {
    super(R.layout.fragment_search);
  }
}
