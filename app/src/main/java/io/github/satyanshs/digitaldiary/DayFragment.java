package io.github.satyanshs.digitaldiary;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.MenuProvider;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.BaseTransientBottomBar;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Month screen: the entries of one month folder, oldest first. The toolbar title is the month
 * ("March 2026") and its overflow has "Filter this month" ({@link SearchFragment}), "Save as PDF
 * or text" ({@link TextExport}), "Change month" ({@link MonthPickerSheet}) and "Delete month".
 * The current month opens at its latest entry, any other at the top.
 *
 * <p>Reached from {@link MonthFragment}, {@link MonthPickerSheet} or the calendar via
 * {@code openMonthAction} with the Safe Args argument {@code folderId}. Tapping an entry opens
 * {@link DayViewFragment} ({@code viewEntryAction}); the "New entry" extended FAB and the empty
 * state's "Write first entry" open {@link DayEditFragment} ({@code addEntryAction}).
 *
 * <p>The list shows {@link EntryPreview}s (title and the first 300 characters only, so a huge
 * entry cannot break the list), sorted by {@link EntryDateComparator#PREVIEWS}. Each card
 * ({@code item_entry.xml}) shows the day number and weekday, the title (or "Untitled"), the mood
 * face and star when set, and up to three lines of the text; an entry dated outside this month
 * also shows its full date.
 *
 * <p>Deleting an entry: swipe it left or right, or long-press it and pick Delete (Edit is there
 * too). The entry goes to the trash and a Snackbar offers Undo, which puts it back unchanged. The same actions are offered to TalkBack as custom
 * accessibility actions.
 *
 * <p>Deleting the month ({@link ConfirmDialogFragment}, survives rotation) uses
 * {@link AppViewModel#deleteFolderForUndo}, returns to the home screen and shows "March 2026
 * deleted" with Undo ({@link AppViewModel#restore}) on the activity's root, so it stays visible on
 * the home screen; it is dismissed when the user navigates elsewhere.
 *
 * <p>Unsaved draft card: if the editor left a draft (crash, process kill, lockout) of a new entry
 * dated in this month or of one of its entries, a card offers "Continue" (opens the editor, which
 * restores the draft without asking) or "Discard". Checked in {@link #onResume}.
 * Uses a fragment-scoped {@link AppViewModel}.
 */
public class DayFragment extends Fragment {
  private static final String REQUEST_DELETE_MONTH = "day_delete_month";
  private static final String REQUEST_DISCARD_DRAFT = "day_discard_draft";
  private static final String STATE_POSITIONED = "positioned";
  private static final String PAYLOAD_TITLE = "title";
  private static final String PAYLOAD_ENTRY_ID = "entryId";
  private static final String PAYLOAD_DRAFT_KEY = "draftKey";
  /** How long "March 2026 deleted · Undo" stays (here and on the home screen). */
  static final int MONTH_UNDO_DURATION_MS = 6000;

  private AppViewModel mViewModel;
  /** Id of the month folder being shown (Safe Args {@code folderId}). */
  private UUID mFolderId;
  private LiveData<DiaryEntry> mFolderLiveData;
  /** The month folder row; null until loaded (and after it is deleted). */
  @Nullable
  private DiaryEntry mFolder;
  private EntryListAdapter mAdapter;
  private TextView mEmptyTitle;
  private View mDraftCard;
  private TextView mDraftText;
  /** The draft the card offers; null if the card is hidden. */
  @Nullable
  private EntryDraft mDraft;
  /** True while the month is being deleted (ignores a second tap). */
  private boolean mDeletingMonth;
  /** True once the list was placed for the first time; later the user's position is kept. */
  private boolean mPositioned;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mFolderId = DayFragmentArgs.fromBundle(requireArguments()).getFolderId();
    mFolderLiveData = mViewModel.getEntry(mFolderId);
    mPositioned = savedInstanceState != null && savedInstanceState.getBoolean(STATE_POSITIONED);
    getChildFragmentManager().setFragmentResultListener(REQUEST_DELETE_MONTH, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        deleteMonth(ConfirmDialogFragment.payload(result).getString(PAYLOAD_TITLE, ""));
      }
    });
    getChildFragmentManager().setFragmentResultListener(REQUEST_DISCARD_DRAFT, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        Bundle payload = ConfirmDialogFragment.payload(result);
        String entryId = payload.getString(PAYLOAD_ENTRY_ID);
        discardDraft(entryId == null ? null : UUID.fromString(entryId), payload.getString(PAYLOAD_DRAFT_KEY));
      }
    });
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_day, container, false);
  }

  /** Wires the list, swipe-to-delete, the FAB, the empty state, the draft card and the menu. */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    RecyclerView list = view.findViewById(R.id.list_entries);
    View emptyState = view.findViewById(R.id.empty_entries);
    mEmptyTitle = view.findViewById(R.id.text_empty_entries_title);
    ExtendedFloatingActionButton fab = view.findViewById(R.id.fab_new_entry);
    mDraftCard = view.findViewById(R.id.card_draft);
    mDraftText = view.findViewById(R.id.text_draft);
    view.findViewById(R.id.button_draft_continue).setOnClickListener(v -> continueDraft());
    view.findViewById(R.id.button_draft_discard).setOnClickListener(v -> confirmDiscardDraft());

    mAdapter = new EntryListAdapter();
    list.setAdapter(mAdapter);
    new ItemTouchHelper(new SwipeToDelete()).attachToRecyclerView(list);
    MonthFragment.shrinkFabOnScroll(list, fab);
    fab.setOnClickListener(v -> addEntry());
    view.findViewById(R.id.button_write_first_entry).setOnClickListener(v -> addEntry());

    mFolderLiveData.observe(getViewLifecycleOwner(), folder -> {
      if (folder == null) return; // not loaded yet, or just deleted (this screen is closing)
      boolean first = mFolder == null;
      mFolder = folder;
      if (first) checkForDraft();
      String title = DateLabels.monthYear(folder.getMonth(), folder.getYear(), Locale.getDefault());
      NavHelper.setTitle(this, title);
      mEmptyTitle.setText(getString(R.string.empty_entries_title, title));
      // "Outside this month" labels depend on the folder's month.
      mAdapter.notifyItemRangeChanged(0, mAdapter.getItemCount());
      placeList(list);
    });
    mViewModel.getEntryPreviewsInFolder(mFolderId).observe(getViewLifecycleOwner(), entries -> {
      List<EntryPreview> sorted = new ArrayList<>(entries);
      Collections.sort(sorted, EntryDateComparator.PREVIEWS);
      mAdapter.submitList(sorted, () -> placeList(list));
      emptyState.setVisibility(sorted.isEmpty() ? View.VISIBLE : View.GONE);
    });

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_day, menu);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_filter_month) {
          if (mFolder == null) return true; // not loaded yet
          DayFragmentDirections.OpenSearchAction action = DayFragmentDirections.openSearchAction();
          action.setFilter(monthFilter(mFolder).encode());
          NavHelper.navigate(DayFragment.this, action);
          return true;
        } else if (item.getItemId() == R.id.action_save_as_text) {
          if (mFolder == null) return true;
          TextExport.start(DayFragment.this, SearchFilter.NONE.withFolder(mFolderId), null,
              DateLabels.monthYear(mFolder.getMonth(), mFolder.getYear(), Locale.getDefault()));
          return true;
        } else if (item.getItemId() == R.id.action_change_month) {
          DayFragmentDirections.EditMonthAction action = DayFragmentDirections.editMonthAction();
          action.setFolderId(mFolderId);
          NavHelper.navigate(DayFragment.this, action);
          return true;
        } else if (item.getItemId() == R.id.action_delete_month) {
          confirmDeleteMonth();
          return true;
        }
        return false;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

    // "Entry added" / "Entry updated" / "Entry deleted" from the editor or the entry view.
    NavHelper.showMessages(this, view);
  }

  @Override
  public void onResume() {
    super.onResume();
    checkForDraft();
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putBoolean(STATE_POSITIONED, mPositioned);
  }

  /** Once the month and its entries are there: opens the current month at its latest entry. */
  private void placeList(@NonNull RecyclerView list) {
    int count = mAdapter.getItemCount();
    if (mPositioned || mFolder == null || count == 0) return;
    mPositioned = true;
    int today = Days.today();
    if (mFolder.getYear() == Days.year(today) && mFolder.getMonth() == Days.month(today)) {
      list.scrollToPosition(count - 1);
    }
  }

  @NonNull
  private static SearchFilter monthFilter(@NonNull DiaryEntry folder) {
    return SearchFilter.NONE.withMonth(folder.getYear(), folder.getMonth());
  }

  /** Opens the editor for a new entry in this month: today, or the 1st of another month. */
  private void addEntry() {
    if (mFolder == null) return; // not loaded yet
    int today = Days.today();
    int[] date = DateLabels.defaultEntryDate(mFolder.getYear(), mFolder.getMonth(),
        Days.year(today), Days.month(today), Days.day(today));
    DayFragmentDirections.AddEntryAction action = DayFragmentDirections.addEntryAction();
    action.setDate(Days.number(date[0], date[1], date[2]));
    NavHelper.navigate(this, action);
  }

  /** Opens the editor for an existing entry. */
  private void editEntry(@NonNull UUID entryId) {
    DayFragmentDirections.EditEntryAction action = DayFragmentDirections.editEntryAction();
    action.setEntryId(entryId);
    NavHelper.navigate(this, action);
  }

  // ===== Draft card =====

  /** Shows the card for the last saved draft of this month: a new entry or changes to one. */
  private void checkForDraft() {
    mViewModel.getOpenDrafts(new DiaryRepository.ResultCallback<List<EntryDraft>>() {
      @Override
      public void onSuccess(@NonNull List<EntryDraft> drafts) {
        if (getView() == null || mFolder == null) return;
        for (EntryDraft draft : drafts) {
          if (draft.entryId == null) {
            if (draft.year == mFolder.getYear() && draft.month == mFolder.getMonth()) {
              showDraftCard(draft, null);
              return;
            }
          } else if (mFolderId.equals(draft.folderId)) {
            observeOnce(mViewModel.getEntry(draft.entryId), entry -> showDraftCard(draft, entry));
            return;
          }
        }
        showDraftCard(null, null);
      }

      @Override
      public void onError(@NonNull Exception e) {
        showDraftCard(null, null);
      }
    });
  }

  private void showDraftCard(@Nullable EntryDraft draft, @Nullable DiaryEntry entry) {
    if (getView() == null) return;
    mDraft = draft;
    if (draft == null) {
      mDraftCard.setVisibility(View.GONE);
      return;
    }
    String when = DateUtils.formatDateTime(requireContext(), draft.updatedAt,
        DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
    if (draft.entryId == null) {
      mDraftText.setText(getString(R.string.draft_banner_new, when));
    } else {
      String title = entry == null || entry.getDesc() == null ? "" : entry.getDesc().trim();
      if (title.isEmpty()) title = getString(R.string.entry_untitled);
      mDraftText.setText(getString(R.string.draft_banner_edit, title, when));
    }
    mDraftCard.setVisibility(View.VISIBLE);
  }

  /** "Continue": opens the editor, which restores the draft without asking. */
  private void continueDraft() {
    EntryDraft draft = mDraft;
    if (draft == null) return;
    DayFragmentDirections.EditEntryAction action = DayFragmentDirections.editEntryAction();
    action.setEntryId(draft.entryId);
    action.setDraftKey(draft.entryId == null ? draft.key : null);
    action.setRestoreDraft(true);
    NavHelper.navigate(this, action);
  }

  private void confirmDiscardDraft() {
    EntryDraft draft = mDraft;
    if (draft == null) return;
    Bundle payload = new Bundle();
    if (draft.entryId != null) payload.putString(PAYLOAD_ENTRY_ID, draft.entryId.toString());
    payload.putString(PAYLOAD_DRAFT_KEY, draft.key);
    ConfirmDialogFragment.builder(REQUEST_DISCARD_DRAFT)
        .title(R.string.draft_discard_title)
        .message(R.string.draft_discard_message)
        .positiveButton(R.string.action_discard)
        .destructive(true)
        .payload(payload)
        .show(getChildFragmentManager(), REQUEST_DISCARD_DRAFT);
  }

  private void discardDraft(@Nullable UUID entryId, @Nullable String draftKey) {
    mViewModel.clearDraft(entryId, draftKey);
    showDraftCard(null, null);
    View view = getView();
    if (view != null) {
      NavHelper.snackbar(this, view, getString(R.string.draft_discarded), Snackbar.LENGTH_SHORT).show();
    }
  }

  // ===== Deleting =====

  /**
   * Moves the entry to the trash and offers Undo, which puts it back as it was.
   */
  private void deleteWithUndo(@NonNull EntryPreview preview) {
    observeOnce(mViewModel.getEntry(preview.id), entry -> {
      if (entry == null) { // already gone
        resetRow(preview.id);
        return;
      }
      mViewModel.delete(entry, new DiaryRepository.ResultCallback<Boolean>() {
        @Override
        public void onSuccess(@Nullable Boolean deleted) {
          View view = getView();
          if (view == null) return;
          NavHelper.snackbar(DayFragment.this, view, getString(R.string.entry_deleted), Snackbar.LENGTH_LONG)
              .setAction(R.string.action_undo, v -> mViewModel.restoreFromTrash(
                  Collections.singletonList(entry.getId()), DiaryRepository.ResultCallback.ignore()))
              .show();
        }

        @Override
        public void onError(@NonNull Exception e) {
          View view = getView();
          if (view == null) return;
          resetRow(preview.id);
          NavHelper.snackbar(DayFragment.this, view, getString(R.string.entry_delete_failed),
              Snackbar.LENGTH_LONG).show();
        }
      });
    });
  }

  /** Redraws a row that was swiped away but not deleted. */
  private void resetRow(@NonNull UUID id) {
    if (getView() == null) return;
    List<EntryPreview> list = mAdapter.getCurrentList();
    for (int i = 0; i < list.size(); i++) {
      if (id.equals(list.get(i).id)) {
        mAdapter.notifyItemChanged(i);
        return;
      }
    }
  }

  /**
   * Toolbar "Delete month": asks (naming the number of entries; survives rotation), then
   * {@link #deleteMonth}.
   */
  private void confirmDeleteMonth() {
    if (mFolder == null || mDeletingMonth) return; // not loaded yet
    String title = DateLabels.monthYear(mFolder.getMonth(), mFolder.getYear(), Locale.getDefault());
    int count = mAdapter.getItemCount();
    String message = count == 0
        ? getString(R.string.delete_month_message_empty)
        : getResources().getQuantityString(R.plurals.delete_month_undoable_message, count, count);
    Bundle payload = new Bundle();
    payload.putString(PAYLOAD_TITLE, title);
    ConfirmDialogFragment.builder(REQUEST_DELETE_MONTH)
        .title(getString(R.string.delete_month_title, title))
        .message(message)
        .positiveButton(R.string.action_delete)
        .destructive(true)
        .payload(payload)
        .show(getChildFragmentManager(), REQUEST_DELETE_MONTH);
  }

  /**
   * Deletes the month with its entries (and drafts), returns to the previous screen and shows
   * "March 2026 deleted" with Undo on the activity's root (this screen is gone by then). Undo
   * re-inserts every deleted row.
   */
  private void deleteMonth(@NonNull String title) {
    if (mDeletingMonth || getView() == null) return;
    mDeletingMonth = true;
    // The NavHostFragment's container outlives this screen; Snackbar.make walks up to the
    // activity's CoordinatorLayout.
    View host = (View) requireView().getParent();
    NavController nav = NavHostFragment.findNavController(this);
    AppViewModel viewModel = mViewModel;
    mViewModel.deleteFolderForUndo(mFolderId, new DiaryRepository.ResultCallback<List<DiaryEntry>>() {
      @Override
      public void onSuccess(@Nullable List<DiaryEntry> rows) {
        mDeletingMonth = false;
        if (isAdded() && getView() != null) nav.popBackStack();
        if (rows == null || rows.isEmpty() || host == null || !host.isAttachedToWindow()) return;
        showMonthUndo(host, nav, viewModel, rows, title);
      }

      @Override
      public void onError(@NonNull Exception e) {
        mDeletingMonth = false;
        View view = getView();
        if (view != null) {
          NavHelper.snackbar(DayFragment.this, view, getString(R.string.month_delete_failed),
              Snackbar.LENGTH_LONG).show();
        }
      }
    });
  }

  /** "March 2026 deleted · Undo" on {@code host}; dismissed when the user navigates on. */
  private static void showMonthUndo(@NonNull View host, @NonNull NavController nav,
                                    @NonNull AppViewModel viewModel, @NonNull List<DiaryEntry> rows,
                                    @NonNull String title) {
    String message = host.getContext().getString(R.string.month_deleted, title);
    Snackbar snackbar = Snackbar.make(host, message, MONTH_UNDO_DURATION_MS)
        .setAction(R.string.action_undo, v -> viewModel.restore(rows, DiaryRepository.ResultCallback.ignore()));
    NavController.OnDestinationChangedListener dismissOnNavigate = new NavController.OnDestinationChangedListener() {
      private boolean mFirst = true;

      @Override
      public void onDestinationChanged(@NonNull NavController controller,
                                       @NonNull androidx.navigation.NavDestination destination,
                                       @Nullable Bundle arguments) {
        // Called at once with the current screen (home); later calls mean "navigated on".
        if (mFirst) {
          mFirst = false;
          return;
        }
        snackbar.dismiss();
      }
    };
    snackbar.addCallback(new BaseTransientBottomBar.BaseCallback<Snackbar>() {
      @Override
      public void onDismissed(Snackbar bar, int event) {
        nav.removeOnDestinationChangedListener(dismissOnNavigate);
      }
    });
    nav.addOnDestinationChangedListener(dismissOnNavigate);
    // Keep the previous screen's FAB ("Write") uncovered once that screen is shown.
    host.post(() -> {
      View fab = findFab(host);
      if (fab != null) snackbar.setAnchorView(fab);
      snackbar.show();
    });
  }

  /** @return the first visible floating action button inside {@code view}, or null. */
  @Nullable
  private static View findFab(@NonNull View view) {
    if (view.getVisibility() != View.VISIBLE) return null;
    if (view instanceof ExtendedFloatingActionButton
        || view instanceof com.google.android.material.floatingactionbutton.FloatingActionButton) {
      return view;
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        View fab = findFab(group.getChildAt(i));
        if (fab != null) return fab;
      }
    }
    return null;
  }

  /** Long-press menu of an entry: Edit / Delete. */
  private void showEntryMenu(@NonNull View anchor, @NonNull EntryPreview entry) {
    PopupMenu popup = new PopupMenu(requireContext(), anchor, Gravity.END);
    popup.inflate(R.menu.menu_entry_row);
    popup.setOnMenuItemClickListener(item -> {
      if (item.getItemId() == R.id.action_edit_entry) {
        editEntry(entry.id);
        return true;
      } else if (item.getItemId() == R.id.action_delete_entry) {
        deleteWithUndo(entry);
        return true;
      }
      return false;
    });
    popup.show();
  }

  /** Delivers the first value of {@code liveData} (Room emits the current row) to {@code callback}. */
  private static <T> void observeOnce(@NonNull LiveData<T> liveData, @NonNull Observer<T> callback) {
    liveData.observeForever(new Observer<T>() {
      @Override
      public void onChanged(T value) {
        liveData.removeObserver(this);
        callback.onChanged(value);
      }
    });
  }

  /** One entry card ({@code item_entry.xml}). */
  private class EntryViewHolder extends RecyclerView.ViewHolder {
    private final TextView mDay;
    private final TextView mWeekday;
    private final TextView mFullDate;
    private final TextView mTitle;
    private final TextView mPreview;
    private final ImageView mMood;
    private final ImageView mFavorite;
    /** Entry currently bound to this holder; read by the listeners at click time. */
    private EntryPreview mEntry;

    EntryViewHolder(@NonNull View itemView) {
      super(itemView);
      mDay = itemView.findViewById(R.id.text_entry_day);
      mWeekday = itemView.findViewById(R.id.text_entry_weekday);
      mFullDate = itemView.findViewById(R.id.text_entry_full_date);
      mTitle = itemView.findViewById(R.id.text_entry_title);
      mPreview = itemView.findViewById(R.id.text_entry_preview);
      mMood = itemView.findViewById(R.id.image_entry_mood);
      mFavorite = itemView.findViewById(R.id.image_entry_favorite);

      itemView.setOnClickListener(v -> NavHelper.navigate(DayFragment.this,
          DayFragmentDirections.viewEntryAction(mEntry.id)));
      itemView.setOnLongClickListener(v -> {
        showEntryMenu(v, mEntry);
        return true;
      });
      // TalkBack users cannot swipe a row; offer the same actions explicitly.
      ViewCompat.addAccessibilityAction(itemView, getString(R.string.action_edit), (v, args) -> {
        editEntry(mEntry.id);
        return true;
      });
      ViewCompat.addAccessibilityAction(itemView, getString(R.string.action_delete), (v, args) -> {
        deleteWithUndo(mEntry);
        return true;
      });
    }

    void bind(@NonNull EntryPreview entry) {
      mEntry = entry;
      Locale locale = Locale.getDefault();
      mDay.setText(String.valueOf(entry.day));
      mWeekday.setText(DateLabels.shortWeekday(entry.year, entry.month, entry.day, locale));

      boolean outsideMonth = mFolder != null
          && (entry.month != mFolder.getMonth() || entry.year != mFolder.getYear());
      mFullDate.setVisibility(outsideMonth ? View.VISIBLE : View.GONE);
      if (outsideMonth) {
        mFullDate.setText(DateLabels.shortDate(entry.year, entry.month, entry.day, locale));
      }

      String title = entry.title == null ? "" : entry.title.trim();
      mTitle.setText(title.isEmpty() ? getString(R.string.entry_untitled) : title);
      String body = entry.preview == null ? "" : entry.preview.trim();
      mPreview.setText(body);
      mPreview.setVisibility(body.isEmpty() ? View.GONE : View.VISIBLE);

      if (entry.mood != null && DiaryEntry.isValidMood(entry.mood)) {
        mMood.setImageResource(MoodPicker.iconFor(entry.mood));
        mMood.setContentDescription(getString(R.string.mood_value_description,
            getString(MoodPicker.labelFor(entry.mood))));
        mMood.setVisibility(View.VISIBLE);
      } else {
        mMood.setVisibility(View.GONE);
      }
      mFavorite.setVisibility(entry.favorite ? View.VISIBLE : View.GONE);
    }
  }

  /** Entry list adapter; {@link DiffUtil} animates inserts, deletes (swipe/undo) and edits. */
  private class EntryListAdapter extends ListAdapter<EntryPreview, EntryViewHolder> {
    EntryListAdapter() {
      super(new DiffUtil.ItemCallback<EntryPreview>() {
        @Override
        public boolean areItemsTheSame(@NonNull EntryPreview a, @NonNull EntryPreview b) {
          return a.id.equals(b.id);
        }

        @Override
        public boolean areContentsTheSame(@NonNull EntryPreview a, @NonNull EntryPreview b) {
          return a.day == b.day && a.month == b.month && a.year == b.year
              && a.favorite == b.favorite && Objects.equals(a.mood, b.mood)
              && Objects.equals(a.title, b.title) && Objects.equals(a.preview, b.preview);
        }
      });
    }

    @NonNull
    @Override
    public EntryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new EntryViewHolder(LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_entry, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull EntryViewHolder holder, int position) {
      holder.bind(getItem(position));
    }
  }

  /**
   * Swipe a card left or right to delete it. While swiping, the uncovered area is painted in the
   * error-container colour with a delete icon on the side being uncovered.
   */
  private class SwipeToDelete extends ItemTouchHelper.SimpleCallback {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private Drawable mIcon;

    SwipeToDelete() {
      super(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT);
    }

    @Override
    public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder,
                          @NonNull RecyclerView.ViewHolder target) {
      return false;
    }

    @Override
    public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
      int position = viewHolder.getBindingAdapterPosition();
      if (position == RecyclerView.NO_POSITION) return;
      deleteWithUndo(mAdapter.getCurrentList().get(position));
    }

    @Override
    public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView recyclerView,
                            @NonNull RecyclerView.ViewHolder viewHolder, float dX, float dY,
                            int actionState, boolean isCurrentlyActive) {
      View item = viewHolder.itemView;
      if (dX != 0f) {
        if (mIcon == null) {
          mIcon = DrawableCompat.wrap(AppCompatResources.getDrawable(item.getContext(), R.drawable.ic_delete)).mutate();
          DrawableCompat.setTint(mIcon, MaterialColors.getColor(item, com.google.android.material.R.attr.colorOnErrorContainer));
        }
        mPaint.setColor(MaterialColors.getColor(item, com.google.android.material.R.attr.colorErrorContainer));
        float radius = item instanceof MaterialCardView ? ((MaterialCardView) item).getRadius() : 0f;
        mRect.set(item.getLeft(), item.getTop(), item.getRight(), item.getBottom());
        c.drawRoundRect(mRect, radius, radius, mPaint);

        int size = mIcon.getIntrinsicWidth();
        int margin = item.getResources().getDimensionPixelSize(R.dimen.screen_padding) + size / 2;
        int top = item.getTop() + (item.getHeight() - size) / 2;
        int left = dX > 0 ? item.getLeft() + margin - size / 2 : item.getRight() - margin - size / 2;
        mIcon.setBounds(left, top, left + size, top + size);
        mIcon.draw(c);
      }
      super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
    }
  }
}
