package io.github.satyanshs.digitaldiary;

import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Search screen (nav destination {@code searchFragment}, opened from the home toolbar and by a
 * tapped {@code #hashtag} in the entry view).
 *
 * <p>A search field (focused with the keyboard up when the screen opens empty; searched ~250 ms
 * after the last keystroke, or at once with the keyboard's search key), filter chips
 * (Favourites; Mood and Year, which open a menu with "Any" to clear them), the number of
 * results, and the results as cards (date, star, title or "Untitled", a snippet with the match
 * highlighted). Tapping a result opens it ({@code viewEntryAction}). With no query and no filter
 * an idle hint is shown; with nothing found, "No matches".
 *
 * <p>Nav argument {@code query} (nullable) pre-fills the field the first time. Query and filters
 * live in {@link SearchViewModel}'s saved state, so they survive rotation and process death.
 * Data: {@link EntrySearch}.
 */
public class SearchFragment extends Fragment {
  /** Delay between the last keystroke and the search. */
  static final long DEBOUNCE_MS = 250;
  /** Menu item ids of the Mood/Year menus: "Any" and then the values. */
  private static final int MENU_ANY = 0;

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private SearchViewModel mSearch;
  private ResultAdapter mAdapter;
  private EditText mField;
  private Chip mFavouritesChip, mMoodChip, mYearChip;
  private List<Integer> mYears = Collections.emptyList();
  /** True while a debounced search is waiting in {@link #mHandler}. */
  private boolean mQueryPending;
  /** Pending debounced search. */
  private final Runnable mApplyQuery = this::applyQuery;

  public SearchFragment() {
    super(R.layout.fragment_search);
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mSearch = new ViewModelProvider(this).get(SearchViewModel.class);
    SearchFragmentArgs args = SearchFragmentArgs.fromBundle(requireArguments());
    mSearch.init(args.getQuery(), args.getFilter());
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mField = view.findViewById(R.id.edit_search);
    mFavouritesChip = view.findViewById(R.id.chip_favourites);
    mMoodChip = view.findViewById(R.id.chip_mood);
    mYearChip = view.findViewById(R.id.chip_year);
    RecyclerView list = view.findViewById(R.id.list_results);
    TextView count = view.findViewById(R.id.text_result_count);
    View empty = view.findViewById(R.id.empty_search);
    TextView emptyTitle = view.findViewById(R.id.text_empty_search_title);
    TextView emptyHint = view.findViewById(R.id.text_empty_search_hint);

    mAdapter = new ResultAdapter();
    list.setAdapter(mAdapter);

    if (PrivacyPrefs.get(requireContext()).isKeyboardLearningOff()) {
      mField.setImeOptions(mField.getImeOptions() | EditorInfoCompat.IME_FLAG_NO_PERSONALIZED_LEARNING);
    }
    if (savedInstanceState == null) {
      mField.setText(mSearch.getQuery());
      mField.setSelection(mField.getText().length());
    }
    mField.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

      @Override
      public void afterTextChanged(Editable s) {
        mHandler.removeCallbacks(mApplyQuery);
        mHandler.postDelayed(mApplyQuery, DEBOUNCE_MS);
        mQueryPending = true;
      }
    });
    mField.setOnEditorActionListener((v, actionId, event) -> {
      if (actionId == EditorInfo.IME_ACTION_SEARCH) {
        mHandler.removeCallbacks(mApplyQuery);
        applyQuery();
        hideKeyboard();
        return true;
      }
      return false;
    });
    // Scrolling the results puts the keyboard away.
    list.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
        if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard();
      }
    });
    if (savedInstanceState == null && mSearch.getQuery().isEmpty()) {
      EditText field = mField;
      field.requestFocus();
      field.post(() -> {
        InputMethodManager imm = ContextCompat.getSystemService(field.getContext(), InputMethodManager.class);
        if (imm != null && field.hasFocus()) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
      });
    }

    mFavouritesChip.setOnClickListener(v ->
        mSearch.setFilter(mSearch.getFilter().withFavoritesOnly(mFavouritesChip.isChecked())));
    mMoodChip.setOnClickListener(v -> {
      showChips(); // A click toggles the check; the menu decides.
      showMoodMenu();
    });
    mYearChip.setOnClickListener(v -> {
      showChips();
      showYearMenu();
    });
    showChips();

    mSearch.getYears().observe(getViewLifecycleOwner(), years -> mYears = years);
    mSearch.getResults().observe(getViewLifecycleOwner(), results -> {
      mAdapter.setQuery(results.request.query.trim());
      mAdapter.submitList(results.rows);
      showChips();
      if (results.isIdle()) {
        count.setVisibility(View.GONE);
        empty.setVisibility(View.VISIBLE);
        emptyTitle.setText(R.string.search_prompt_title);
        emptyHint.setText(R.string.search_prompt_hint);
      } else {
        int n = results.rows.size();
        count.setVisibility(View.VISIBLE);
        count.setText(getResources().getQuantityString(R.plurals.search_result_count, n, n));
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        emptyTitle.setText(R.string.search_empty_title);
        emptyHint.setText(R.string.search_empty_hint);
      }
    });
  }

  @Override
  public void onDestroyView() {
    // Search what was typed before the view goes (e.g. a tap on a result within the debounce).
    mHandler.removeCallbacks(mApplyQuery);
    if (mQueryPending) applyQuery();
    mField = null;
    super.onDestroyView();
  }

  /** Hands the field's text to the view model (debounced from typing). */
  private void applyQuery() {
    mQueryPending = false;
    if (mField != null) mSearch.setQuery(mField.getText().toString());
  }

  private void hideKeyboard() {
    InputMethodManager imm = ContextCompat.getSystemService(requireContext(), InputMethodManager.class);
    if (imm != null && mField != null) imm.hideSoftInputFromWindow(mField.getWindowToken(), 0);
  }

  /** Shows the current filters on the chips (checked state and "Mood: Good" / "2025"). */
  private void showChips() {
    SearchFilter filter = mSearch.getFilter();
    mFavouritesChip.setChecked(filter.favoritesOnly);
    mMoodChip.setChecked(!filter.moods.isEmpty());
    mMoodChip.setText(!filter.moods.isEmpty() ? moodLabel(filter.moods.get(0)) : getString(R.string.search_filter_mood));
    mYearChip.setChecked(filter.hasDates());
    mYearChip.setText(filter.from != null ? String.valueOf(Days.year(filter.from)) : getString(R.string.search_filter_year));
  }

  private void showMoodMenu() {
    PopupMenu popup = new PopupMenu(requireContext(), mMoodChip, Gravity.START);
    Menu menu = popup.getMenu();
    menu.add(Menu.NONE, MENU_ANY, 0, R.string.search_filter_any_mood);
    // Best first.
    for (int mood = DiaryEntry.MOOD_MAX; mood >= DiaryEntry.MOOD_MIN; mood--) {
      menu.add(Menu.NONE, mood, DiaryEntry.MOOD_MAX - mood + 1, moodLabel(mood));
    }
    popup.setOnMenuItemClickListener(item -> {
      int id = item.getItemId();
      mSearch.setFilter(mSearch.getFilter().withMoods(id == MENU_ANY
          ? Collections.<Integer>emptyList() : Collections.singletonList(id)));
      showChips();
      return true;
    });
    popup.show();
  }

  private void showYearMenu() {
    PopupMenu popup = new PopupMenu(requireContext(), mYearChip, Gravity.START);
    Menu menu = popup.getMenu();
    menu.add(Menu.NONE, MENU_ANY, 0, R.string.search_filter_any_year);
    int order = 1;
    for (Integer year : mYears) {
      menu.add(Menu.NONE, year, order++, String.valueOf(year));
    }
    popup.setOnMenuItemClickListener(item -> {
      int id = item.getItemId();
      mSearch.setFilter(id == MENU_ANY ? mSearch.getFilter().withDates(null, null)
          : mSearch.getFilter().withYear(id));
      showChips();
      return true;
    });
    popup.show();
  }

  /** @return the label of mood 1-5, e.g. "Good". */
  @NonNull
  String moodLabel(int mood) {
    return getString(moodLabelRes(mood));
  }

  /** @return the string resource of mood 1-5. */
  static int moodLabelRes(int mood) {
    switch (mood) {
      case 1: return R.string.mood_1;
      case 2: return R.string.mood_2;
      case 3: return R.string.mood_3;
      case 4: return R.string.mood_4;
      default: return R.string.mood_5;
    }
  }

  /**
   * @return {@code text} with {@code start..end} highlighted in the theme's primary-container
   *         colours and bold (works in every palette, light and dark)
   */
  @NonNull
  static CharSequence highlight(@NonNull View themed, @NonNull String text, int start, int end) {
    if (start < 0 || end > text.length() || start >= end) return text;
    SpannableString spannable = new SpannableString(text);
    int background = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorPrimaryContainer);
    int foreground = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorOnPrimaryContainer);
    spannable.setSpan(new BackgroundColorSpan(background), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    spannable.setSpan(new ForegroundColorSpan(foreground), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    spannable.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    return spannable;
  }

  /** One result card ({@code item_search_result.xml}). */
  private class ResultHolder extends RecyclerView.ViewHolder {
    private final TextView mDate, mTitle, mSnippet;
    private EntryRow mEntry;

    ResultHolder(@NonNull View itemView) {
      super(itemView);
      mDate = itemView.findViewById(R.id.text_result_date);
      mTitle = itemView.findViewById(R.id.text_result_title);
      mSnippet = itemView.findViewById(R.id.text_result_snippet);
      itemView.setOnClickListener(v -> {
        hideKeyboard();
        NavHelper.navigate(SearchFragment.this, SearchFragmentDirections.viewEntryAction(mEntry.id));
      });
    }

    void bind(@NonNull EntryRow entry, @NonNull String query) {
      mEntry = entry;
      String date = DateLabels.mediumDate(entry.year, entry.month, entry.day, Locale.getDefault());
      mDate.setText(date);
      mDate.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, entry.favorite ? R.drawable.ic_star_small : 0, 0);
      mDate.setContentDescription(entry.favorite ? date + ", " + getString(R.string.search_favourite) : null);

      String title = entry.title == null ? "" : entry.title.trim();
      if (title.isEmpty()) {
        mTitle.setText(R.string.entry_untitled);
      } else {
        SearchSnippet match = SearchSnippet.of(title, query);
        mTitle.setText(match.hasMatch()
            ? highlight(mTitle, match.text, match.matchStart, match.matchEnd) : title);
      }

      SearchSnippet snippet = SearchSnippet.of(entry.text, query);
      mSnippet.setVisibility(snippet.text.trim().isEmpty() ? View.GONE : View.VISIBLE);
      mSnippet.setText(snippet.hasMatch()
          ? highlight(mSnippet, snippet.text, snippet.matchStart, snippet.matchEnd)
          : snippet.text);
    }
  }

  /** Result list; rebinding everything when the query changes keeps the highlights right. */
  private class ResultAdapter extends ListAdapter<EntryRow, ResultHolder> {
    private String mQuery = "";

    ResultAdapter() {
      super(new DiffUtil.ItemCallback<EntryRow>() {
        @Override
        public boolean areItemsTheSame(@NonNull EntryRow a, @NonNull EntryRow b) {
          return a.id.equals(b.id);
        }

        @Override
        public boolean areContentsTheSame(@NonNull EntryRow a, @NonNull EntryRow b) {
          return a.year == b.year && a.month == b.month && a.day == b.day
              && a.favorite == b.favorite && Objects.equals(a.title, b.title)
              && Objects.equals(a.text, b.text);
        }
      });
    }

    @SuppressWarnings("NotifyDataSetChanged") // the highlight of every row depends on the query
    void setQuery(@NonNull String query) {
      if (query.equals(mQuery)) return;
      mQuery = query;
      notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ResultHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new ResultHolder(LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_search_result, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ResultHolder holder, int position) {
      holder.bind(getItem(position), mQuery);
    }
  }
}
