package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.util.Pair;
import androidx.core.view.MenuProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.MaterialDatePicker;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Search screen (nav destination {@code searchFragment}).
 *
 * <p>A search field (searched ~250 ms after the last keystroke, or at once with the keyboard's
 * search key), a row of filter chips ({@link SearchChips}; Dates, Tags and Mood open a sheet that
 * applies at once), the number of entries found and their cards ({@link SearchResultAdapter}),
 * latest first. With neither text nor filter it lists the latest entries. Tapping a card opens the
 * reading screen, which then swipes through the entries found ({@link FoundEntries}).
 *
 * <p>The nav arguments {@code query} and {@code filter} ({@link SearchFilter#encode}) are the
 * search to start with. {@link SearchViewModel} keeps the present one through rotation and process
 * death.
 */
public class SearchFragment extends Fragment {
  /** Delay between the last keystroke and the search. */
  static final long DEBOUNCE_MS = 250;
  private static final String TAG_SHEET = "search_sheet";
  private static final String TAG_OWN_DATES = "search_own_dates";

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private SearchViewModel mSearch;
  /** True until the screen that has just been opened is shown for the first time. */
  private boolean mOpening;
  private EditText mField;
  private HorizontalScrollView mChipScroll;
  private ChipGroup mChipGroup;
  private final Map<SearchChips.Chip, Chip> mChips = new EnumMap<>(SearchChips.Chip.class);
  private List<SearchChips.Chip> mChipOrder = Collections.emptyList();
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
    mOpening = mSearch.init(args.getQuery(), args.getFilter());

    // MaterialDatePicker is final, so its window is marked secure from here: its dialog exists
    // when its view has been created, which is before it is shown.
    getChildFragmentManager().registerFragmentLifecycleCallbacks(
        new FragmentManager.FragmentLifecycleCallbacks() {
          @Override
          public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                            @NonNull View v, @Nullable Bundle state) {
            if (f instanceof DialogFragment) SecureWindows.apply(((DialogFragment) f).getDialog());
          }
        }, false);
    Fragment picker = getChildFragmentManager().findFragmentByTag(TAG_OWN_DATES);
    if (picker instanceof MaterialDatePicker) listenTo((MaterialDatePicker<?>) picker);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mField = view.findViewById(R.id.edit_search);
    mChipScroll = view.findViewById(R.id.scroll_search_filters);
    mChipGroup = view.findViewById(R.id.chips_search_filters);
    mChips.clear();
    mChipOrder = Collections.emptyList();
    RecyclerView list = view.findViewById(R.id.list_results);
    setUpField(savedInstanceState == null);

    // Scrolling the results puts the keyboard away.
    list.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
        if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard();
      }
    });
    view.findViewById(R.id.button_clear_filters).setOnClickListener(v ->
        mSearch.setFilter(SearchFilter.NONE));

    SearchResultAdapter adapter = new SearchResultAdapter(this::open);
    list.setAdapter(adapter);
    mSearch.getRequest().observe(getViewLifecycleOwner(), request -> showFilter());
    mSearch.getChoices().observe(getViewLifecycleOwner(), choices -> showFilter());
    mSearch.getResults().observe(getViewLifecycleOwner(), results -> {
      if (adapter.show(results)) list.scrollToPosition(0);
      showHeading(view, results);
      requireActivity().invalidateMenu();
    });
    addMenu();
  }

  private void setUpField(boolean fill) {
    if (PrivacyPrefs.get(requireContext()).isKeyboardLearningOff()) {
      mField.setImeOptions(
          mField.getImeOptions() | EditorInfoCompat.IME_FLAG_NO_PERSONALIZED_LEARNING);
    }
    if (fill) {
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
      if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
      mHandler.removeCallbacks(mApplyQuery);
      applyQuery();
      hideKeyboard();
      return true;
    });
    if (mOpening && mSearch.getQuery().isEmpty() && mSearch.getFilter().isEmpty()) {
      EditText field = mField;
      field.requestFocus();
      field.post(() -> {
        InputMethodManager imm =
            ContextCompat.getSystemService(field.getContext(), InputMethodManager.class);
        if (imm != null && field.hasFocus()) {
          imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        }
      });
    }
    mOpening = false;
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
    InputMethodManager imm =
        ContextCompat.getSystemService(requireContext(), InputMethodManager.class);
    if (imm != null && mField != null) imm.hideSoftInputFromWindow(mField.getWindowToken(), 0);
  }

  /** "3 entries", "Latest entries", or the text for an empty list. */
  private void showHeading(@NonNull View view, @NonNull SearchViewModel.Results results) {
    int found = results.rows.size();
    boolean idle = results.request.isIdle();
    TextView heading = view.findViewById(R.id.text_result_count);
    heading.setText(!idle ? getResources().getQuantityString(R.plurals.entry_count, found, found)
        : found == 0 ? "" : getString(R.string.search_latest));
    ViewCompat.setAccessibilityHeading(heading, idle);
    view.findViewById(R.id.empty_search).setVisibility(found == 0 ? View.VISIBLE : View.GONE);
    ((TextView) view.findViewById(R.id.text_empty_search_title))
        .setText(idle ? R.string.search_diary_empty_title : R.string.search_empty_title);
    ((TextView) view.findViewById(R.id.text_empty_search_hint))
        .setText(idle ? R.string.search_diary_empty_hint : R.string.search_empty_hint);
  }

  /** The entry is one of those shown, so the reading screen can swipe through all of them. */
  private void open(@NonNull EntryRow entry) {
    hideKeyboard();
    NavBackStackEntry here =
        NavHostFragment.findNavController(this).getCurrentBackStackEntry();
    if (here == null || here.getDestination().getId() != R.id.searchFragment) return; // double tap
    List<UUID> found = mSearch.resultIds();
    // The latest entries are no search result: from there one can swipe through the whole diary.
    if (!found.isEmpty()) FoundEntries.put(here, found);
    SearchFragmentDirections.ViewEntryAction action =
        SearchFragmentDirections.viewEntryAction(entry.id);
    action.setFromSearch(!found.isEmpty());
    NavHelper.navigate(this, action);
  }

  // ===== Filter chips =====

  private void showFilter() {
    View view = getView();
    if (view == null) return;
    SearchFilter filter = mSearch.getFilter();
    SearchViewModel.Choices choices = mSearch.getChoices().getValue();
    List<SearchChips.Chip> order =
        SearchChips.order(filter, choices != null && !choices.tags.isEmpty());
    for (SearchChips.Chip kind : order) showChip(kind, filter);
    if (!order.equals(mChipOrder)) {
      boolean scroll = !mChipOrder.isEmpty();
      mChipOrder = order;
      mChipGroup.removeAllViews();
      for (SearchChips.Chip kind : order) mChipGroup.addView(mChips.get(kind));
      if (scroll) {
        // What was just set is in front now.
        mChipScroll.post(() -> mChipScroll.smoothScrollTo(
            mChipGroup.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                ? mChipGroup.getWidth() : 0, 0));
      }
    }
    view.findViewById(R.id.button_clear_filters)
        .setVisibility(filter.isEmpty() ? View.GONE : View.VISIBLE);
  }

  private void showChip(@NonNull SearchChips.Chip kind, @NonNull SearchFilter filter) {
    Chip chip = mChips.get(kind);
    if (chip == null) {
      chip = (Chip) LayoutInflater.from(mChipGroup.getContext())
          .inflate(R.layout.item_search_filter, mChipGroup, false);
      mChips.put(kind, chip);
    }
    SearchChips.Texts texts = SearchChips.of(getResources());
    Locale locale = Locale.getDefault();
    boolean set = SearchChips.isSet(kind, filter);
    String name = getString(kind.name);
    String label = SearchChips.label(kind, filter, texts, locale);
    chip.setText(label);
    chip.setChecked(set);
    chip.setContentDescription(!set || kind == SearchChips.Chip.FAVOURITES ? name
        : getString(R.string.search_filter_description, name,
            SearchChips.spokenValue(kind, filter, texts, locale)));

    boolean opens = kind == SearchChips.Chip.DATES || kind == SearchChips.Chip.TAGS
        || kind == SearchChips.Chip.MOOD;
    chip.setCloseIconVisible(set || opens);
    chip.setCloseIconResource(set ? R.drawable.ic_close : R.drawable.ic_arrow_drop_down);
    chip.setCloseIconContentDescription(
        getString(set ? R.string.search_filter_remove : R.string.search_filter_choose, label));
    View.OnClickListener remove = v ->
        mSearch.setFilter(SearchChips.without(kind, mSearch.getFilter()));
    View.OnClickListener choose = v -> {
      showFilter(); // a tap toggles the chip; only the filter decides whether it is on
      openSheet(kind);
    };
    View.OnClickListener tap = opens ? choose
        : set ? remove : v -> mSearch.setFilter(mSearch.getFilter().withFavoritesOnly(true));
    chip.setOnClickListener(tap);
    chip.setOnCloseIconClickListener(set ? remove : tap);
  }

  private void openSheet(@NonNull SearchChips.Chip kind) {
    FragmentManager fm = getChildFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG_SHEET) != null) return;
    hideKeyboard();
    SecureBottomSheet sheet = kind == SearchChips.Chip.DATES ? new SearchDatesSheet()
        : kind == SearchChips.Chip.TAGS ? new SearchTagsSheet() : new SearchMoodsSheet();
    sheet.show(fm, TAG_SHEET);
  }

  // ===== Own dates =====

  /** Asks for the first and last day; called by {@link SearchDatesSheet}. */
  void pickOwnDates() {
    FragmentManager fm = getChildFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG_OWN_DATES) != null) return;
    MaterialDatePicker.Builder<Pair<Long, Long>> builder =
        MaterialDatePicker.Builder.dateRangePicker().setTitleText(R.string.search_dates_own);
    Integer from = DateChoice.realDate(mSearch.getFilter().from);
    Integer to = DateChoice.realDate(mSearch.getFilter().to);
    // The picker's calendar only has these years.
    if (from != null && to != null && from <= to && Days.year(from) >= 1900
        && Days.year(to) <= 2100) {
      builder.setSelection(new Pair<>(millis(from), millis(to)));
    }
    MaterialDatePicker<Pair<Long, Long>> picker = builder.build();
    listenTo(picker);
    picker.show(fm, TAG_OWN_DATES);
  }

  private void listenTo(@NonNull MaterialDatePicker<?> picker) {
    picker.addOnPositiveButtonClickListener(selection -> {
      if (!(selection instanceof Pair)) return;
      Object from = ((Pair<?, ?>) selection).first;
      Object to = ((Pair<?, ?>) selection).second;
      if (!(from instanceof Long) || !(to instanceof Long)) return;
      mSearch.setFilter(mSearch.getFilter().withDates(date((Long) from), date((Long) to)));
    });
  }

  private static long millis(int date) {
    return DateLabels.toUtcMillis(Days.year(date), Days.month(date), Days.day(date));
  }

  private static int date(long utcMillis) {
    int[] date = DateLabels.fromUtcMillis(utcMillis);
    return Days.number(date[0], date[1], date[2]);
  }

  // ===== Toolbar =====

  private void addMenu() {
    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_search, menu);
      }

      @Override
      public void onPrepareMenu(@NonNull Menu menu) {
        menu.findItem(R.id.action_save_found).setVisible(!mSearch.resultIds().isEmpty());
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() != R.id.action_save_found) return false;
        SearchViewModel.Results results = mSearch.getResults().getValue();
        if (results == null) return true;
        hideKeyboard();
        SearchViewModel.Request request = results.request;
        TextExport.start(SearchFragment.this, request.filter, request.query,
            SearchChips.resultName(request.query, request.filter, SearchChips.of(getResources()),
                Locale.getDefault()));
        return true;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
  }

  /** @return the string resource of mood 1-5. */
  @StringRes
  static int moodLabelRes(int mood) {
    return MoodPicker.labelFor(mood);
  }
}
