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
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;

import java.util.Locale;

/**
 * Home screen (nav_graph start destination, toolbar title "Digital Diary"): the list of months,
 * newest first.
 *
 * <p>Each row ({@code item_month.xml}) shows a round month badge, "March 2026" and the number of
 * entries. Tapping a row opens it ({@link DayFragment}, action {@code openMonthAction}); its ⋮
 * button or a long press opens a popup menu with "Change month" (the {@link MonthPickerSheet},
 * action {@code editMonthAction}) and "Delete month" (a confirmation naming the entry count). The
 * "New month" extended FAB opens the same sheet in create mode. The toolbar's gear opens
 * {@link SettingsFragment} ({@code openSettingsAction}), which holds backup, theme and
 * delete-all.
 *
 * <p>Data: {@link AppViewModel#getFolderSummaries()} (folder rows plus entry counts, sorted by
 * the query). In the UI a folder is called a "month".
 */
public class MonthFragment extends Fragment {
  private AppViewModel mViewModel;
  private MonthListAdapter mAdapter;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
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
    list.setAdapter(mAdapter);
    fab.setOnClickListener(v -> NavHelper.navigate(this, MonthFragmentDirections.editMonthAction()));
    shrinkFabOnScroll(list, fab);

    mViewModel.getFolderSummaries().observe(getViewLifecycleOwner(), summaries -> {
      mAdapter.submitList(summaries);
      emptyState.setVisibility(summaries.isEmpty() ? View.VISIBLE : View.GONE);
    });

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_month, menu);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_settings) {
          NavHelper.navigate(MonthFragment.this, MonthFragmentDirections.openSettingsAction());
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
   * Asks before deleting a month and all its entries (there is no undo), then deletes them on
   * the background executor and confirms with a Snackbar.
   */
  private void confirmDelete(@NonNull FolderSummary summary) {
    String title = monthTitle(summary.folder);
    String message = summary.entryCount == 0
        ? getString(R.string.delete_month_message_empty)
        : getResources().getQuantityString(R.plurals.delete_month_message,
            summary.entryCount, summary.entryCount);
    Dialogs.show(Dialogs.destructive(requireContext())
        .setTitle(getString(R.string.delete_month_title, title))
        .setMessage(message)
        .setNegativeButton(R.string.action_cancel, null)
        .setPositiveButton(R.string.action_delete, (dialog, which) -> {
          mViewModel.deleteFolder(summary.folder.getId());
          View view = getView();
          if (view != null) {
            NavHelper.snackbar(this, view, getString(R.string.month_deleted, title), Snackbar.LENGTH_SHORT).show();
          }
        }));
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
