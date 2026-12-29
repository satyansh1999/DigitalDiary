package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavDestination;
import androidx.navigation.NavDirections;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Home screen (nav_graph start destination). Its header (search field, lock, settings) is in the
 * toolbar of {@link MainActivity}; everything else is one list ({@link HomeAdapter}):
 *
 * <ul>
 *   <li>the Calendar and Statistics cards with the days written this month and the streak
 *       ({@link HomeSummary});</li>
 *   <li>a line for unsaved entries (date only): Continue, or {@link DraftsSheet} if there are
 *       several; a long press discards after a question;</li>
 *   <li>the look back line, which opens {@link LookBackSheet};</li>
 *   <li>the years ({@link HomeRow#years}): a tap opens or closes one, which is remembered
 *       ({@link HomePrefs}); a long press offers to save it as a file and its statistics; the +
 *       of the latest year opens {@link MonthPickerSheet};</li>
 *   <li>the months: a tap opens one ({@link DayFragment}); ⋮ or a long press opens its menu.
 *       "Delete month" asks first and offers Undo ({@link AppViewModel#restore}).</li>
 * </ul>
 *
 * <p>"Write" opens what {@link WriteTarget} finds for today; a long press asks for another date.
 * In the UI a folder is called a "month".
 */
public class MonthFragment extends Fragment implements HomeAdapter.Listener {
  private static final String REQUEST_DELETE_MONTH = "month_fragment_delete_month";
  private static final String REQUEST_DISCARD_DRAFT = "month_fragment_discard_draft";
  private static final String PAYLOAD_FOLDER_ID = "folder_id";
  private static final String PAYLOAD_TITLE = "title";
  private static final String PAYLOAD_ENTRY_ID = "entry_id";
  private static final String PAYLOAD_DRAFT_KEY = "draft_key";
  private static final String TAG_DATE_PICKER = "writeDatePicker";

  private AppViewModel mViewModel;
  private HomePrefs mPrefs;
  private HomeAdapter mAdapter;
  /** What the list shows; null until loaded. Nothing is shown before all three are there. */
  @Nullable private List<FolderSummary> mMonths;
  @Nullable private List<EntryStat> mStats;
  @Nullable private List<EntryDraft> mDrafts;
  /** True while looking up what "Write" opens (ignores more taps). */
  private boolean mFindingTarget;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mPrefs = new HomePrefs(requireContext());
    FragmentManager fm = getChildFragmentManager();
    fm.setFragmentResultListener(REQUEST_DELETE_MONTH, this, (key, result) -> {
      if (!ConfirmDialogFragment.isConfirmed(result)) return;
      Bundle payload = ConfirmDialogFragment.payload(result);
      String id = payload.getString(PAYLOAD_FOLDER_ID);
      String title = payload.getString(PAYLOAD_TITLE, "");
      if (id != null) deleteMonth(UUID.fromString(id), title);
    });
    fm.setFragmentResultListener(REQUEST_DISCARD_DRAFT, this, (key, result) -> {
      if (!ConfirmDialogFragment.isConfirmed(result)) return;
      discardDraft(mViewModel, ConfirmDialogFragment.payload(result));
      loadDrafts();
      View view = getView();
      if (view != null) {
        NavHelper.snackbar(this, view, getString(R.string.draft_discarded), Snackbar.LENGTH_SHORT).show();
      }
    });
    // MaterialDatePicker is final, so its window is made secure from outside, before it is shown
    // (also when it comes back after a rotation).
    fm.registerFragmentLifecycleCallbacks(new FragmentManager.FragmentLifecycleCallbacks() {
      @Override
      public void onFragmentViewCreated(@NonNull FragmentManager manager, @NonNull Fragment f,
                                        @NonNull View v, @Nullable Bundle state) {
        if (f instanceof DialogFragment) SecureWindows.apply(((DialogFragment) f).getDialog());
      }
    }, false);
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_month, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    RecyclerView list = view.findViewById(R.id.list_months);
    mAdapter = new HomeAdapter(this);
    list.setAdapter(mAdapter);

    ExtendedFloatingActionButton fab = view.findViewById(R.id.fab_write);
    fab.setOnClickListener(v -> write(Days.today()));
    fab.setOnLongClickListener(v -> {
      showDatePicker();
      return true;
    });
    ViewCompat.addAccessibilityAction(fab, getString(R.string.home_write_other_day), (v, args) -> {
      showDatePicker();
      return true;
    });
    shrinkFabOnScroll(list, fab);
    // A picker restored after rotation lost its listener; attach it again.
    MaterialDatePicker<?> picker =
        (MaterialDatePicker<?>) getChildFragmentManager().findFragmentByTag(TAG_DATE_PICKER);
    if (picker != null) attachDatePicker(picker);

    mViewModel.getFolderSummaries().observe(getViewLifecycleOwner(), months -> {
      mMonths = months;
      render();
    });
    mViewModel.statsRows().observe(getViewLifecycleOwner(), stats -> {
      mStats = stats;
      render();
    });

    // E.g. "March 2026 deleted" from DayFragment.
    NavHelper.showMessages(this, view);
  }

  @Override
  public void onResume() {
    super.onResume();
    loadDrafts();
    render(); // the day may have changed
  }

  @Override
  public void onDestroyView() {
    super.onDestroyView();
    mAdapter = null;
    mDrafts = null; // the editor may change them before this screen is back
  }

  /** Reads the unsaved entries again; {@link DraftsSheet} calls this after it discarded one. */
  void loadDrafts() {
    mViewModel.getOpenDrafts(new DiaryRepository.ResultCallback<List<EntryDraft>>() {
      @Override
      public void onSuccess(@NonNull List<EntryDraft> drafts) {
        mDrafts = drafts;
        render();
      }

      @Override
      public void onError(@NonNull Exception e) {
        mDrafts = Collections.emptyList();
        render();
      }
    });
  }

  private void render() {
    if (mAdapter == null || !isAdded() || mMonths == null || mStats == null || mDrafts == null) return;
    HomeSummary summary = HomeSummary.of(mStats, Days.today());
    List<HomeRow> rows = new ArrayList<>();
    rows.add(HomeRow.shortcuts(summary.daysThisMonth, summary.streak));
    if (!mDrafts.isEmpty()) rows.add(HomeRow.draft(draftText(mDrafts), mDrafts.size()));
    if (summary.entries > 0) rows.add(lookBackRow(summary));
    if (mMonths.isEmpty()) {
      rows.add(HomeRow.empty());
    } else {
      rows.addAll(HomeRow.years(mMonths, mPrefs.toggledYears()));
    }
    mAdapter.submitList(rows);
  }

  /** "Unsaved entry, 12 Dec" (with the year if it isn't this one) or "2 drafts". */
  @NonNull
  private String draftText(@NonNull List<EntryDraft> drafts) {
    int count = drafts.size();
    if (count > 1) return getResources().getQuantityString(R.plurals.home_drafts, count, count);
    EntryDraft draft = drafts.get(0);
    return getString(R.string.home_draft, DateUtils.formatDateTime(requireContext(),
        DateLabels.toUtcMillis(draft.year, draft.month, draft.day),
        DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_UTC));
  }

  @NonNull
  private HomeRow lookBackRow(@NonNull HomeSummary summary) {
    int count = summary.onThisDay > 0 ? summary.onThisDay : summary.thisWeek;
    if (count == 0) {
      String random = getString(R.string.look_back_random);
      return HomeRow.lookBack(random, random);
    }
    String part = getString(summary.onThisDay > 0 ? R.string.look_back_day : R.string.look_back_week);
    return HomeRow.lookBack(getString(R.string.look_back_line, part, String.valueOf(count)),
        getString(R.string.look_back_line, part,
            getResources().getQuantityString(R.plurals.entry_count, count, count)));
  }

  /**
   * Collapses the extended FAB to an icon while scrolling down and expands it again when
   * scrolling up, so it covers less of the list.
   */
  static void shrinkFabOnScroll(@NonNull RecyclerView list, @NonNull ExtendedFloatingActionButton fab) {
    list.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
        if (dy > 0 && fab.isExtended()) fab.shrink();
        else if (dy < 0 && !fab.isExtended()) fab.extend();
      }
    });
  }

  // ===== Write =====

  /**
   * Opens the editor with what {@link WriteTarget} finds for a date ({@link Days#number}). The
   * lookup takes a moment: if the user has gone elsewhere meanwhile, nothing opens.
   */
  private void write(int date) {
    if (mFindingTarget) return;
    mFindingTarget = true;
    mViewModel.findWriteTarget(date, new DiaryRepository.ResultCallback<WriteTarget>() {
      @Override
      public void onSuccess(@NonNull WriteTarget target) {
        mFindingTarget = false;
        if (isInFront()) openEditor(target.editorArgs());
      }

      @Override
      public void onError(@NonNull Exception e) {
        mFindingTarget = false;
        View view = getView();
        if (view == null) return;
        NavHelper.snackbar(MonthFragment.this, view, getString(R.string.home_write_failed),
            Snackbar.LENGTH_LONG).show();
      }
    });
  }

  private boolean isInFront() {
    if (getView() == null || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
      return false;
    }
    NavDestination current = NavHostFragment.findNavController(this).getCurrentDestination();
    return current != null && current.getId() == R.id.monthFragment;
  }

  private void openEditor(@NonNull Bundle args) {
    NavHelper.navigate(this, new NavDirections() {
      @Override
      public int getActionId() {
        return R.id.addEntryAction;
      }

      @NonNull
      @Override
      public Bundle getArguments() {
        return args;
      }
    });
  }

  private void showDatePicker() {
    FragmentManager fm = getChildFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG_DATE_PICKER) != null) return;
    int today = Days.today();
    MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
        .setTitleText(R.string.home_write_other_day)
        .setSelection(DateLabels.toUtcMillis(Days.year(today), Days.month(today), Days.day(today)))
        .build();
    attachDatePicker(picker);
    picker.show(fm, TAG_DATE_PICKER);
  }

  private void attachDatePicker(@NonNull MaterialDatePicker<?> picker) {
    picker.addOnPositiveButtonClickListener(selection -> {
      if (!(selection instanceof Long)) return;
      int[] date = DateLabels.fromUtcMillis((Long) selection);
      write(Days.number(date[0], date[1], date[2]));
    });
  }

  @Override
  public void onWriteFirstEntry() {
    write(Days.today());
  }

  @Override
  public void onImport() {
    BackupFlows.startImport(requireActivity());
  }

  // ===== Cards and lines =====

  @Override
  public void onOpenCalendar() {
    NavHelper.navigate(this, MonthFragmentDirections.openCalendarAction());
  }

  @Override
  public void onOpenStats() {
    NavHelper.navigate(this, MonthFragmentDirections.openStatsAction());
  }

  @Override
  public void onOpenDrafts() {
    if (mDrafts == null || mDrafts.isEmpty()) return;
    FragmentManager fm = getChildFragmentManager();
    if (mDrafts.size() == 1) {
      continueDraft(mDrafts.get(0));
    } else if (!fm.isStateSaved() && fm.findFragmentByTag(DraftsSheet.TAG) == null) {
      new DraftsSheet().show(fm, DraftsSheet.TAG);
    }
  }

  @Override
  public void onDiscardDraft() {
    if (mDrafts == null || mDrafts.size() != 1) return;
    confirmDiscard(getChildFragmentManager(), REQUEST_DISCARD_DRAFT, mDrafts.get(0));
  }

  /** Opens the editor, which takes the draft over without asking. */
  void continueDraft(@NonNull EntryDraft draft) {
    openEditor(new DayEditFragmentArgs.Builder().setEntryId(draft.entryId)
        .setDraftKey(draft.entryId == null ? draft.key : null)
        .setRestoreDraft(true).build().toBundle());
  }

  /** Asks before discarding; hand the confirmed payload to {@link #discardDraft}. */
  static void confirmDiscard(@NonNull FragmentManager fm, @NonNull String requestKey,
                             @NonNull EntryDraft draft) {
    Bundle payload = new Bundle();
    if (draft.entryId != null) payload.putString(PAYLOAD_ENTRY_ID, draft.entryId.toString());
    payload.putString(PAYLOAD_DRAFT_KEY, draft.key);
    ConfirmDialogFragment.builder(requestKey)
        .title(R.string.draft_discard_title)
        .message(R.string.draft_discard_message)
        .positiveButton(R.string.action_discard)
        .destructive(true)
        .payload(payload)
        .show(fm, requestKey);
  }

  static void discardDraft(@NonNull AppViewModel viewModel, @NonNull Bundle payload) {
    String entryId = payload.getString(PAYLOAD_ENTRY_ID);
    viewModel.clearDraft(entryId == null ? null : UUID.fromString(entryId),
        payload.getString(PAYLOAD_DRAFT_KEY));
  }

  @Override
  public void onOpenLookBack() {
    FragmentManager fm = getChildFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(LookBackSheet.TAG) != null) return;
    new LookBackSheet().show(fm, LookBackSheet.TAG);
  }

  // ===== Years =====

  @Override
  public void onToggleYear(int year, boolean open) {
    mPrefs.setYearOpen(year, open);
    render();
  }

  @Override
  public void onNewMonth() {
    NavHelper.navigate(this, MonthFragmentDirections.editMonthAction());
  }

  @Override
  public void onYearMenu(@NonNull View anchor, int year) {
    PopupMenu popup = new PopupMenu(requireContext(), anchor);
    popup.inflate(R.menu.menu_year);
    popup.getMenu().findItem(R.id.action_year_stats)
        .setTitle(getString(R.string.home_year_stats, String.valueOf(year)));
    popup.setOnMenuItemClickListener(item -> {
      if (item.getItemId() == R.id.action_save_as_text) {
        onExportYear(year);
        return true;
      } else if (item.getItemId() == R.id.action_year_stats) {
        onYearStats(year);
        return true;
      }
      return false;
    });
    popup.show();
  }

  @Override
  public void onExportYear(int year) {
    TextExport.start(this, SearchFilter.NONE.withYear(year), null, String.valueOf(year));
  }

  @Override
  public void onYearStats(int year) {
    MonthFragmentDirections.OpenStatsAction action = MonthFragmentDirections.openStatsAction();
    action.setYear(year);
    NavHelper.navigate(this, action);
  }

  // ===== Months =====

  @Override
  public void onOpenMonth(@NonNull FolderSummary month) {
    NavHelper.navigate(this, MonthFragmentDirections.openMonthAction(month.folder.getId()));
  }

  @Override
  public void onMonthMenu(@NonNull View anchor, @NonNull FolderSummary summary) {
    DiaryEntry folder = summary.folder;
    SearchFilter filter = SearchFilter.NONE.withMonth(folder.getYear(), folder.getMonth());
    PopupMenu popup = new PopupMenu(requireContext(), anchor, Gravity.END);
    popup.inflate(R.menu.menu_month_row);
    popup.setOnMenuItemClickListener(item -> {
      int id = item.getItemId();
      if (id == R.id.action_filter_month) {
        MonthFragmentDirections.OpenSearchAction action = MonthFragmentDirections.openSearchAction();
        action.setFilter(filter.encode());
        NavHelper.navigate(this, action);
        return true;
      } else if (id == R.id.action_save_as_text) {
        TextExport.start(this, SearchFilter.NONE.withFolder(folder.getId()), null,
            monthTitle(folder));
        return true;
      } else if (id == R.id.action_change_month) {
        MonthFragmentDirections.EditMonthAction action = MonthFragmentDirections.editMonthAction();
        action.setFolderId(folder.getId());
        NavHelper.navigate(this, action);
        return true;
      } else if (id == R.id.action_delete_month) {
        confirmDelete(summary);
        return true;
      }
      return false;
    });
    popup.show();
  }

  /** @return "March 2026" for this month, in the device language. */
  private static String monthTitle(@NonNull DiaryEntry folder) {
    return DateLabels.monthYear(folder.getMonth(), folder.getYear(), Locale.getDefault());
  }

  /**
   * Asks before deleting a month and all its entries ({@link ConfirmDialogFragment}, so the
   * question survives rotation); the answer arrives in the listener set up in {@link #onCreate}.
   */
  private void confirmDelete(@NonNull FolderSummary summary) {
    String title = monthTitle(summary.folder);
    String message = summary.entryCount == 0
        ? getString(R.string.delete_month_message_empty_undoable)
        : getResources().getQuantityString(R.plurals.delete_month_undoable_message,
            summary.entryCount, summary.entryCount);
    Bundle payload = new Bundle();
    payload.putString(PAYLOAD_FOLDER_ID, summary.folder.getId().toString());
    payload.putString(PAYLOAD_TITLE, title);
    ConfirmDialogFragment.builder(REQUEST_DELETE_MONTH)
        .title(getString(R.string.delete_month_title, title))
        .message(message)
        .positiveButton(R.string.action_delete)
        .destructive(true)
        .payload(payload)
        .show(getChildFragmentManager(), "confirm_delete_month");
  }

  /**
   * Deletes the month and its entries, then shows "March 2026 deleted" with <b>Undo</b>, which
   * re-inserts exactly the deleted rows.
   */
  private void deleteMonth(@NonNull UUID folderId, @NonNull String title) {
    mViewModel.deleteFolderForUndo(folderId, new DiaryRepository.ResultCallback<List<DiaryEntry>>() {
      @Override
      public void onSuccess(List<DiaryEntry> rows) {
        loadDrafts(); // those of the month's entries are gone
        View view = getView();
        if (view == null || rows == null || rows.isEmpty()) return;
        NavHelper.snackbar(MonthFragment.this, view, getString(R.string.month_deleted, title),
                DayFragment.MONTH_UNDO_DURATION_MS)
            .setAction(R.string.action_undo, v -> restore(rows))
            .show();
      }

      @Override
      public void onError(Exception e) {
        View view = getView();
        if (view == null) return;
        NavHelper.snackbar(MonthFragment.this, view, getString(R.string.month_delete_failed_named, title),
            Snackbar.LENGTH_LONG).show();
      }
    });
  }

  /** Undo of {@link #deleteMonth}. */
  private void restore(@NonNull List<DiaryEntry> rows) {
    mViewModel.restore(rows, new DiaryRepository.ResultCallback<Integer>() {
      @Override
      public void onSuccess(Integer count) {
        // The list updates itself (LiveData).
      }

      @Override
      public void onError(Exception e) {
        View view = getView();
        if (view == null) return;
        NavHelper.snackbar(MonthFragment.this, view, getString(R.string.month_restore_failed),
            Snackbar.LENGTH_LONG).show();
      }
    });
  }
}
