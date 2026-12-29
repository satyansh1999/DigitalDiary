package io.github.satyanshs.digitaldiary;

import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

/**
 * Reading screen: one entry per page ({@link EntryPageAdapter}), swiped through by date, with the
 * dates of the entries before and after in a bar at the bottom. The toolbar has the star
 * (favourite, saved at once with {@link AppViewModel#setFavorite}), an Edit icon
 * ({@link DayEditFragment}, {@code editEntryAction}) and Delete in the overflow (asks first, then
 * returns to the previous screen, which offers Undo). They act on the page shown.
 *
 * <p>Reached via {@code viewEntryAction} with the Safe Args argument {@code entryId}. The pages are
 * the whole diary or, with {@code fromSearch}, the entries that were found ({@link FoundEntries}).
 * Which ones and the one shown are in {@link EntryPagesViewModel}. Every time the view is created
 * the order is read again, so the pages are right after an edit has changed a date.
 */
public class DayViewFragment extends Fragment implements EntryPageAdapter.Host {
  private static final String REQUEST_DELETE = "view_delete";
  private static final String PAYLOAD_ENTRY_ID = "entryId";

  private AppViewModel mViewModel;
  private EntryPagesViewModel mReader;
  /** The entry of the page shown; null until loaded. */
  @Nullable
  private DiaryEntry mEntry;
  private EntryPageAdapter mAdapter;
  private ViewPager2 mPager;
  private View mBar;
  private MaterialButton mPrevious, mNext;
  @Nullable
  private DiaryEntry mPreviousEntry, mNextEntry;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mReader = new ViewModelProvider(this).get(EntryPagesViewModel.class);
    if (mReader.isNew()) {
      DayViewFragmentArgs args = DayViewFragmentArgs.fromBundle(requireArguments());
      mReader.init(args.getEntryId(), args.getFromSearch() ? FoundEntries.get(searchBelow()) : null);
    }
    getChildFragmentManager().setFragmentResultListener(REQUEST_DELETE, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        deleteEntry(ConfirmDialogFragment.payload(result).getString(PAYLOAD_ENTRY_ID));
      }
    });
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_day_view, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mEntry = mPreviousEntry = mNextEntry = null;
    mBar = view.findViewById(R.id.bar_entry_pages);
    mPrevious = view.findViewById(R.id.button_previous_entry);
    mNext = view.findViewById(R.id.button_next_entry);
    setUpButton(mPrevious, R.drawable.ic_chevron_left, -1);
    setUpButton(mNext, R.drawable.ic_chevron_right, 1);

    mAdapter = new EntryPageAdapter(getViewLifecycleOwner(), this);
    mPager = view.findViewById(R.id.pager_entries);
    mPager.setSaveEnabled(false); // the view model knows the page, also when the order changes
    mPager.setOffscreenPageLimit(1);
    mPager.setAdapter(mAdapter);
    mPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
      @Override
      public void onPageSelected(int position) {
        mReader.show(position);
      }
    });

    mReader.getPages().observe(getViewLifecycleOwner(), this::showPages);
    mReader.getShown().observe(getViewLifecycleOwner(), entry -> {
      EntryPages pages = mReader.getPages().getValue();
      // null: not loaded yet, or just deleted (this screen is closing).
      if (entry == null || pages == null || !entry.getId().equals(pages.id(0))) return;
      mEntry = entry;
      showNeighbours();
      requireActivity().invalidateMenu();
    });
    mReader.getPrevious().observe(getViewLifecycleOwner(), entry -> {
      mPreviousEntry = entry;
      showNeighbours();
    });
    mReader.getNext().observe(getViewLifecycleOwner(), entry -> {
      mNextEntry = entry;
      showNeighbours();
    });
    mReader.refresh();

    addMenu();
    // "Entry updated" from the editor.
    NavHelper.showMessages(this, view.findViewById(R.id.frame_entry_pages));
  }

  private void showPages(@NonNull EntryPages pages) {
    if (pages.isEmpty()) { // the entry was deleted from another screen, and nothing is left
      NavHostFragment.findNavController(this).popBackStack();
      return;
    }
    if (mEntry != null && !mEntry.getId().equals(pages.id(0))) {
      mEntry = null;
      requireActivity().invalidateMenu();
    }
    mAdapter.setIds(pages.ids);
    if (mPager.getCurrentItem() != pages.index) mPager.setCurrentItem(pages.index, false);
    mBar.setVisibility(pages.ids.size() > 1 ? View.VISIBLE : View.GONE);
  }

  // ===== Bar with the neighbours =====

  private void setUpButton(@NonNull MaterialButton button, @DrawableRes int icon, int step) {
    Drawable arrow = AppCompatResources.getDrawable(requireContext(), icon);
    if (arrow != null) {
      arrow = arrow.mutate();
      arrow.setAutoMirrored(true);
    }
    button.setIcon(arrow);
    button.setOnClickListener(v -> {
      View focused = mPager.findFocus();
      if (focused != null) focused.clearFocus(); // ends a selection
      mPager.setCurrentItem(mPager.getCurrentItem() + step);
    });
  }

  private void showNeighbours() {
    showNeighbour(mPrevious, mPreviousEntry, R.string.reading_previous);
    showNeighbour(mNext, mNextEntry, R.string.reading_next);
  }

  private void showNeighbour(@NonNull MaterialButton button, @Nullable DiaryEntry entry,
                             @StringRes int description) {
    button.setVisibility(entry == null ? View.INVISIBLE : View.VISIBLE);
    if (entry == null) return;
    Locale locale = Locale.getDefault();
    int year = entry.getYear(), month = entry.getMonth(), day = entry.getDay();
    boolean sameYear = mEntry == null || mEntry.getYear() == year;
    button.setText(sameYear ? shortDayMonth(year, month, day, locale)
        : DateLabels.shortDate(year, month, day, locale));
    button.setContentDescription(getString(description, sameYear
        ? DateLabels.dayMonth(year, month, day, locale)
        : DateLabels.fullDate(year, month, day, locale)));
  }

  /** "3 Dec" */
  @NonNull
  private static String shortDayMonth(int year, int month, int day, @NonNull Locale locale) {
    SimpleDateFormat format =
        new SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale);
    format.setTimeZone(TimeZone.getTimeZone("UTC"));
    return format.format(new Date(DateLabels.toUtcMillis(year, month, day)));
  }

  // ===== EntryPageAdapter.Host =====

  @NonNull
  @Override
  public LiveData<DiaryEntry> getEntry(@NonNull UUID id) {
    return mReader.getEntry(id);
  }

  /** While text is selected, dragging must not turn the page. */
  @Override
  public void onSelecting(boolean selecting) {
    mPager.setUserInputEnabled(!selecting);
  }

  /**
   * Opens Search with this tag. If this entry was itself opened from the search for a tag, the new
   * search takes the place of that one: going from tag to tag would pile up screens without end.
   */
  @Override
  public void onTagClicked(@NonNull String tag) {
    DayViewFragmentDirections.SearchTagAction action = DayViewFragmentDirections.searchTagAction();
    action.setFilter(SearchFilter.NONE.withTags(Collections.singletonList(tag),
        SearchFilter.TagMode.ANY).encode());
    NavBackStackEntry search = searchBelow();
    if (search == null || !isTagSearch(search)) {
      NavHelper.navigate(this, action);
      return;
    }
    NavController nav = NavHostFragment.findNavController(this);
    if (nav.getCurrentDestination() == null
        || nav.getCurrentDestination().getId() != R.id.dayViewFragment) {
      return; // a double tap
    }
    nav.navigate(action, new NavOptions.Builder()
        .setPopUpTo(R.id.searchFragment, true)
        .setEnterAnim(R.anim.nav_enter).setExitAnim(R.anim.nav_exit)
        .setPopEnterAnim(R.anim.nav_pop_enter).setPopExitAnim(R.anim.nav_pop_exit)
        .build());
  }

  /** The Search screen this one was opened from, or null. */
  @Nullable
  private NavBackStackEntry searchBelow() {
    NavBackStackEntry below = NavHostFragment.findNavController(this).getPreviousBackStackEntry();
    return below != null && below.getDestination().getId() == R.id.searchFragment ? below : null;
  }

  /** Whether that Search screen was opened by tapping a tag. */
  private static boolean isTagSearch(@NonNull NavBackStackEntry search) {
    Bundle arguments = search.getArguments();
    if (arguments == null) return false;
    SearchFilter filter =
        SearchFilter.decode(SearchFragmentArgs.fromBundle(arguments).getFilter());
    return filter.hasTags()
        && filter.withTags(Collections.<String>emptyList(), SearchFilter.TagMode.ANY).isEmpty();
  }

  // ===== Toolbar =====

  private void addMenu() {
    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_day_view, menu);
      }

      @Override
      public void onPrepareMenu(@NonNull Menu menu) {
        boolean favorite = mEntry != null && mEntry.isFavorite();
        MenuItem star = menu.findItem(R.id.action_toggle_favorite);
        star.setIcon(favorite ? R.drawable.ic_star : R.drawable.ic_star_border);
        star.setTitle(favorite ? R.string.action_favorite_remove : R.string.action_favorite_add);
        star.setEnabled(mEntry != null);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        // All actions are ignored until the entry has loaded.
        if (item.getItemId() == R.id.action_edit_entry) {
          if (mEntry != null) {
            DayViewFragmentDirections.EditEntryAction action =
                DayViewFragmentDirections.editEntryAction();
            action.setEntryId(mEntry.getId());
            NavHelper.navigate(DayViewFragment.this, action);
          }
          return true;
        } else if (item.getItemId() == R.id.action_delete_entry) {
          if (mEntry != null) confirmDelete(mEntry.getId());
          return true;
        } else if (item.getItemId() == R.id.action_toggle_favorite) {
          if (mEntry != null) toggleFavorite(mEntry);
          return true;
        }
        return false;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
  }

  /** Stars/un-stars at once; the LiveData then redraws the icon. */
  private void toggleFavorite(@NonNull DiaryEntry entry) {
    boolean favorite = !entry.isFavorite();
    mViewModel.setFavorite(entry.getId(), favorite, new DiaryRepository.ResultCallback<Boolean>() {
      @Override
      public void onSuccess(@Nullable Boolean exists) {
        if (exists == null || !exists) return;
        showMessage(favorite ? R.string.favorite_added : R.string.favorite_removed,
            Snackbar.LENGTH_SHORT);
      }

      @Override
      public void onError(@NonNull Exception e) {
        // Nothing changed; the star keeps showing the stored state.
      }
    });
  }

  private void showMessage(@StringRes int message, int duration) {
    View view = getView();
    if (view == null) return;
    NavHelper.snackbar(this, view.findViewById(R.id.frame_entry_pages), getString(message), duration)
        .show();
  }

  /** Asks first (survives rotation). */
  private void confirmDelete(@NonNull UUID entryId) {
    Bundle payload = new Bundle();
    payload.putString(PAYLOAD_ENTRY_ID, entryId.toString());
    ConfirmDialogFragment.builder(REQUEST_DELETE)
        .title(R.string.delete_entry_title)
        .message(R.string.reading_delete_message)
        .positiveButton(R.string.action_delete)
        .destructive(true)
        .payload(payload)
        .show(getChildFragmentManager(), REQUEST_DELETE);
  }

  /** Moves the entry to the trash and returns to the previous screen, which offers Undo. */
  private void deleteEntry(@Nullable String entryId) {
    DiaryEntry entry = mEntry;
    if (entry == null || !entry.getId().toString().equals(entryId)) return;
    mViewModel.delete(entry, new DiaryRepository.ResultCallback<Boolean>() {
      @Override
      public void onSuccess(@Nullable Boolean deleted) {
        if (!isAdded() || getView() == null) return;
        FragmentManager screens = getParentFragmentManager();
        NavHostFragment.findNavController(DayViewFragment.this).popBackStack();
        if (!screens.isStateSaved()) screens.executePendingTransactions();
        showUndo(screens.getPrimaryNavigationFragment(), mViewModel, entry.getId());
      }

      @Override
      public void onError(@NonNull Exception e) {
        showMessage(R.string.entry_delete_failed, Snackbar.LENGTH_LONG);
      }
    });
  }

  /** "Entry deleted · Undo" on the screen that is visible now. */
  private static void showUndo(@Nullable Fragment screen, @NonNull AppViewModel viewModel,
                               @NonNull UUID entryId) {
    if (screen == null || screen.getView() == null) return;
    List<UUID> ids = Collections.singletonList(entryId);
    NavHelper.snackbar(screen, screen.requireView(), screen.getString(R.string.entry_deleted),
            Snackbar.LENGTH_LONG)
        .setAction(R.string.action_undo, v ->
            viewModel.restoreFromTrash(ids, DiaryRepository.ResultCallback.ignore()))
        .show();
  }
}
