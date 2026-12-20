package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Home screen (nav_graph start destination, toolbar title "Digital Diary"): the list of months,
 * newest first.
 *
 * <p>Each row ({@code item_month.xml}) shows a round month badge, "March 2026" and the number of
 * entries. Tapping a row opens it ({@link DayFragment}, action {@code openMonthAction}); its ⋮
 * button or a long press opens a popup menu with "Change month" (the {@link MonthPickerSheet},
 * action {@code editMonthAction}) and "Delete month" (a rotation-safe
 * {@link ConfirmDialogFragment} naming the entry count; the month is deleted with
 * {@link AppViewModel#deleteFolderForUndo} and a Snackbar offers <b>Undo</b>, which puts the rows
 * back with {@link AppViewModel#restore}). The "New month" extended FAB opens the same sheet in
 * create mode.
 *
 * <p>Toolbar: Search ({@link SearchFragment}), Calendar ({@link CalendarFragment}), the gear for
 * {@link SettingsFragment} (backup, theme, delete-all), and Statistics ({@link StatsFragment}) in
 * the overflow. Other menu providers (e.g. the Activity's) may add their own items.
 *
 * <p>Above the list, an "On this day" card ({@code item_on_this_day.xml}) lists entries dated
 * today's day and month in earlier years ({@link AppViewModel#onThisDay}); it is hidden when
 * there are none, shows up to {@link #ON_THIS_DAY_COLLAPSED} rows and expands for more. It is
 * part of the list (a {@link ConcatAdapter} header), so it scrolls away with it.
 *
 * <p>Data: {@link AppViewModel#getFolderSummaries()} (folder rows plus entry counts, sorted by
 * the query). In the UI a folder is called a "month".
 */
public class MonthFragment extends Fragment {
  /** Rows of the "On this day" card before "Show n more". */
  static final int ON_THIS_DAY_COLLAPSED = 3;
  private static final String REQUEST_DELETE_MONTH = "month_fragment_delete_month";
  private static final String PAYLOAD_FOLDER_ID = "folder_id";
  private static final String PAYLOAD_TITLE = "title";
  private static final String STATE_ON_THIS_DAY_EXPANDED = "on_this_day_expanded";

  private AppViewModel mViewModel;
  private MonthListAdapter mAdapter;
  private OnThisDayAdapter mOnThisDayAdapter;
  private boolean mOnThisDayExpanded;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    if (savedInstanceState != null) {
      mOnThisDayExpanded = savedInstanceState.getBoolean(STATE_ON_THIS_DAY_EXPANDED);
    }
    getChildFragmentManager().setFragmentResultListener(REQUEST_DELETE_MONTH, this, (key, result) -> {
      if (!ConfirmDialogFragment.isConfirmed(result)) return;
      Bundle payload = ConfirmDialogFragment.payload(result);
      String id = payload.getString(PAYLOAD_FOLDER_ID);
      String title = payload.getString(PAYLOAD_TITLE, "");
      if (id != null) deleteMonth(UUID.fromString(id), title);
    });
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putBoolean(STATE_ON_THIS_DAY_EXPANDED, mOnThisDayExpanded);
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_month, container, false);
  }

  /**
   * Wires the list, the empty state, the FAB and the toolbar menu, and observes the months.
   * Everything observed here is tied to the view's lifecycle.
   */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    RecyclerView list = view.findViewById(R.id.list_months);
    View emptyState = view.findViewById(R.id.empty_months);
    ExtendedFloatingActionButton fab = view.findViewById(R.id.fab_new_month);

    mAdapter = new MonthListAdapter();
    mOnThisDayAdapter = new OnThisDayAdapter();
    list.setAdapter(new ConcatAdapter(mOnThisDayAdapter, mAdapter));
    fab.setOnClickListener(v -> NavHelper.navigate(this, MonthFragmentDirections.editMonthAction()));
    shrinkFabOnScroll(list, fab);

    mViewModel.getFolderSummaries().observe(getViewLifecycleOwner(), summaries -> {
      mAdapter.submitList(summaries);
      emptyState.setVisibility(summaries.isEmpty() ? View.VISIBLE : View.GONE);
    });

    Calendar today = Calendar.getInstance();
    mViewModel.onThisDay(today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH),
        today.get(Calendar.YEAR)).observe(getViewLifecycleOwner(), entries ->
        mOnThisDayAdapter.setEntries(entries, today.get(Calendar.YEAR)));

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_month, menu);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_settings) {
          NavHelper.navigate(MonthFragment.this, MonthFragmentDirections.openSettingsAction());
          return true;
        } else if (id == R.id.action_search) {
          NavHelper.navigate(MonthFragment.this, MonthFragmentDirections.openSearchAction());
          return true;
        } else if (id == R.id.action_calendar) {
          NavHelper.navigate(MonthFragment.this, MonthFragmentDirections.openCalendarAction());
          return true;
        } else if (id == R.id.action_stats) {
          NavHelper.navigate(MonthFragment.this, MonthFragmentDirections.openStatsAction());
          return true;
        }
        return false;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

    // E.g. "March 2026 deleted" from DayFragment.
    NavHelper.showMessages(this, view);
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

  /** @return "March 2026" for this month, in the device language. */
  private static String monthTitle(@NonNull DiaryEntry folder) {
    return DateLabels.monthYear(folder.getMonth(), folder.getYear(), Locale.getDefault());
  }

  /** Popup menu of one row: "Change month" / "Delete month". */
  private void showRowMenu(@NonNull View anchor, @NonNull FolderSummary summary) {
    PopupMenu popup = new PopupMenu(requireContext(), anchor, Gravity.END);
    popup.inflate(R.menu.menu_month_row);
    popup.setOnMenuItemClickListener(item -> {
      if (item.getItemId() == R.id.action_change_month) {
        MonthFragmentDirections.EditMonthAction action = MonthFragmentDirections.editMonthAction();
        action.setFolderId(summary.folder.getId());
        NavHelper.navigate(this, action);
        return true;
      } else if (item.getItemId() == R.id.action_delete_month) {
        confirmDelete(summary);
        return true;
      }
      return false;
    });
    popup.show();
  }

  /**
   * Asks before deleting a month and all its entries ({@link ConfirmDialogFragment}, so the
   * question survives rotation); the answer arrives in the listener set up in {@link #onCreate}.
   */
  private void confirmDelete(@NonNull FolderSummary summary) {
    String title = monthTitle(summary.folder);
    String message = summary.entryCount == 0
        ? getString(R.string.delete_month_message_empty_undoable)
        : getResources().getQuantityString(R.plurals.delete_month_message_undoable,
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

  /** @return the title of an entry for a one-line list: its title, else the text's start, else "Untitled". */
  @NonNull
  static String displayTitle(@NonNull EntryPreview entry, @NonNull String untitled) {
    if (entry.title != null && !entry.title.trim().isEmpty()) return entry.title.trim();
    if (entry.preview != null && !entry.preview.trim().isEmpty()) {
      return entry.preview.trim().replace('\n', ' ');
    }
    return untitled;
  }

  /**
   * The "On this day" card: a list adapter with zero items (nothing from earlier years, card
   * hidden) or one (the card).
   */
  private class OnThisDayAdapter extends RecyclerView.Adapter<OnThisDayHolder> {
    private List<EntryPreview> mEntries = Collections.emptyList();
    private int mCurrentYear;

    void setEntries(@Nullable List<EntryPreview> entries, int currentYear) {
      boolean hadCard = !mEntries.isEmpty();
      mEntries = entries == null ? Collections.<EntryPreview>emptyList() : new ArrayList<>(entries);
      mCurrentYear = currentYear;
      boolean hasCard = !mEntries.isEmpty();
      if (hadCard && hasCard) notifyItemChanged(0);
      else if (hadCard) notifyItemRemoved(0);
      else if (hasCard) notifyItemInserted(0);
    }

    @Override
    public int getItemCount() {
      return mEntries.isEmpty() ? 0 : 1;
    }

    @NonNull
    @Override
    public OnThisDayHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new OnThisDayHolder(LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_on_this_day, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull OnThisDayHolder holder, int position) {
      holder.bind(mEntries, mCurrentYear);
    }
  }

  /** View holder of the "On this day" card. */
  private class OnThisDayHolder extends RecyclerView.ViewHolder {
    private final ViewGroup mRows;
    private final MaterialButton mMore;

    OnThisDayHolder(@NonNull View itemView) {
      super(itemView);
      mRows = itemView.findViewById(R.id.rows_on_this_day);
      mMore = itemView.findViewById(R.id.button_on_this_day_more);
      mMore.setOnClickListener(v -> {
        mOnThisDayExpanded = !mOnThisDayExpanded;
        mOnThisDayAdapter.notifyItemChanged(0);
      });
    }

    void bind(@NonNull List<EntryPreview> entries, int currentYear) {
      mRows.removeAllViews();
      LayoutInflater inflater = LayoutInflater.from(mRows.getContext());
      int shown = mOnThisDayExpanded ? entries.size() : Math.min(entries.size(), ON_THIS_DAY_COLLAPSED);
      String untitled = getString(R.string.entry_untitled);
      for (int i = 0; i < shown; i++) {
        EntryPreview entry = entries.get(i);
        View row = inflater.inflate(R.layout.item_on_this_day_row, mRows, false);
        int years = Math.max(1, currentYear - entry.year);
        String when = getResources().getQuantityString(R.plurals.on_this_day_years_ago, years, years);
        String title = displayTitle(entry, untitled);
        ((TextView) row.findViewById(R.id.text_on_this_day_when)).setText(when);
        ((TextView) row.findViewById(R.id.text_on_this_day_entry)).setText(title);
        row.setContentDescription(getString(R.string.on_this_day_row_description, when, title));
        UUID id = entry.id;
        row.setOnClickListener(v -> NavHelper.navigate(MonthFragment.this,
            MonthFragmentDirections.viewEntryAction(id)));
        mRows.addView(row);
      }
      int hidden = entries.size() - ON_THIS_DAY_COLLAPSED;
      if (hidden <= 0) {
        mMore.setVisibility(View.GONE);
      } else {
        mMore.setVisibility(View.VISIBLE);
        mMore.setText(mOnThisDayExpanded
            ? getString(R.string.on_this_day_show_less)
            : getResources().getQuantityString(R.plurals.on_this_day_show_more, hidden, hidden));
      }
    }
  }

  /** One row of the month list ({@code item_month.xml}). */
  private class MonthViewHolder extends RecyclerView.ViewHolder {
    private final TextView mBadge;
    private final TextView mTitle;
    private final TextView mCount;
    private final View mMore;
    /** Month currently bound to this holder; read by the listeners at click time. */
    private FolderSummary mSummary;

    MonthViewHolder(@NonNull View itemView) {
      super(itemView);
      mBadge = itemView.findViewById(R.id.text_month_badge);
      mTitle = itemView.findViewById(R.id.text_month_title);
      mCount = itemView.findViewById(R.id.text_month_count);
      mMore = itemView.findViewById(R.id.button_month_more);

      itemView.setOnClickListener(v -> NavHelper.navigate(MonthFragment.this,
          MonthFragmentDirections.openMonthAction(mSummary.folder.getId())));
      mMore.setOnClickListener(v -> showRowMenu(mMore, mSummary));
      itemView.setOnLongClickListener(v -> {
        showRowMenu(mMore, mSummary);
        return true;
      });
    }

    void bind(@NonNull FolderSummary summary) {
      mSummary = summary;
      DiaryEntry folder = summary.folder;
      mBadge.setText(DateLabels.monthBadge(folder.getMonth(), Locale.getDefault()));
      mTitle.setText(monthTitle(folder));
      mCount.setText(summary.entryCount == 0
          ? getString(R.string.entry_count_none)
          : getResources().getQuantityString(R.plurals.entry_count, summary.entryCount, summary.entryCount));
    }
  }

  /** Month list adapter; {@link DiffUtil} animates only the rows that changed. */
  private class MonthListAdapter extends ListAdapter<FolderSummary, MonthViewHolder> {
    MonthListAdapter() {
      super(new DiffUtil.ItemCallback<FolderSummary>() {
        @Override
        public boolean areItemsTheSame(@NonNull FolderSummary a, @NonNull FolderSummary b) {
          return a.folder.getId().equals(b.folder.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull FolderSummary a, @NonNull FolderSummary b) {
          return a.folder.getMonth() == b.folder.getMonth()
              && a.folder.getYear() == b.folder.getYear()
              && a.entryCount == b.entryCount;
        }
      });
    }

    @NonNull
    @Override
    public MonthViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new MonthViewHolder(LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_month, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull MonthViewHolder holder, int position) {
      holder.bind(getItem(position));
    }
  }
}
