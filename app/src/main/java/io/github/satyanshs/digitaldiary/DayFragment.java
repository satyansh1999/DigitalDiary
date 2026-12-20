package io.github.satyanshs.digitaldiary;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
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
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.MenuProvider;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Month screen: the entries of one month folder, oldest first. The toolbar title is the month
 * ("March 2026") and its overflow has "Change month" ({@link MonthPickerSheet}) and
 * "Delete month".
 *
 * <p>Reached from {@link MonthFragment} or {@link MonthPickerSheet} via {@code openMonthAction}
 * with the Safe Args argument {@code folderId}. Tapping an entry opens {@link DayViewFragment}
 * ({@code viewEntryAction}); the "New entry" extended FAB and the empty state's "Write first
 * entry" open {@link DayEditFragment} ({@code addEntryAction}).
 *
 * <p>Deleting an entry: swipe it left or right, or long-press it and pick Delete (Edit is there
 * too). It is deleted at once and a Snackbar offers Undo, which inserts the same row again. The
 * same actions are offered to TalkBack as custom accessibility actions.
 *
 * <p>Each card ({@code item_entry.xml}) shows the day number and weekday, the title (or
 * "Untitled") and up to three lines of the body; an entry dated outside this month also shows its
 * full date. Uses a fragment-scoped {@link AppViewModel}.
 */
public class DayFragment extends Fragment {
  private AppViewModel mViewModel;
  /** Id of the month folder being shown (Safe Args {@code folderId}). */
  private UUID mFolderId;
  private LiveData<DiaryEntry> mFolderLiveData;
  /** The month folder row; null until loaded (and after it is deleted). */
  @Nullable
  private DiaryEntry mFolder;
  private EntryListAdapter mAdapter;
  private TextView mEmptyTitle;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mFolderId = DayFragmentArgs.fromBundle(requireArguments()).getFolderId();
    mFolderLiveData = mViewModel.getEntry(mFolderId);
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_day, container, false);
  }

  /** Wires the list, swipe-to-delete, the FAB, the empty state and the toolbar menu. */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    RecyclerView list = view.findViewById(R.id.list_entries);
    View emptyState = view.findViewById(R.id.empty_entries);
    mEmptyTitle = view.findViewById(R.id.text_empty_entries_title);
    ExtendedFloatingActionButton fab = view.findViewById(R.id.fab_new_entry);

    mAdapter = new EntryListAdapter();
    list.setAdapter(mAdapter);
    new ItemTouchHelper(new SwipeToDelete()).attachToRecyclerView(list);
    MonthFragment.shrinkFabOnScroll(list, fab);
    fab.setOnClickListener(v -> addEntry());
    view.findViewById(R.id.button_write_first_entry).setOnClickListener(v -> addEntry());

    mFolderLiveData.observe(getViewLifecycleOwner(), folder -> {
      if (folder == null) return; // not loaded yet, or just deleted (this screen is closing)
      mFolder = folder;
      String title = DateLabels.monthYear(folder.getMonth(), folder.getYear(), Locale.getDefault());
      NavHelper.setTitle(this, title);
      mEmptyTitle.setText(getString(R.string.empty_entries_title, title));
      // "Outside this month" labels depend on the folder's month.
      mAdapter.notifyItemRangeChanged(0, mAdapter.getItemCount());
    });
    mViewModel.getEntriesInFolder(mFolderId).observe(getViewLifecycleOwner(), entries -> {
      List<DiaryEntry> sorted = new ArrayList<>(entries);
      Collections.sort(sorted, new EntryDateComparator());
      mAdapter.submitList(sorted);
      emptyState.setVisibility(sorted.isEmpty() ? View.VISIBLE : View.GONE);
    });

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_day, menu);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_change_month) {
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

  /** Opens the editor for a new entry in this month. */
  private void addEntry() {
    NavHelper.navigate(this, DayFragmentDirections.addEntryAction(mFolderId));
  }

  /** Opens the editor for an existing entry. */
  private void editEntry(@NonNull DiaryEntry entry) {
    DayFragmentDirections.EditEntryAction action = DayFragmentDirections.editEntryAction(mFolderId);
    action.setEntryId(entry.getId());
    NavHelper.navigate(this, action);
  }

  /** Deletes {@code entry} at once and offers Undo (re-inserts the same row, same id). */
  private void deleteWithUndo(@NonNull DiaryEntry entry) {
    mViewModel.delete(entry);
    View view = getView();
    if (view == null) return;
    NavHelper.snackbar(this, view, getString(R.string.entry_deleted), Snackbar.LENGTH_LONG)
        .setAction(R.string.action_undo, v -> mViewModel.insert(entry))
        .show();
  }

  /**
   * Toolbar "Delete month": asks (naming the number of entries), then deletes the folder and its
   * entries and returns to the home screen, which shows "March 2026 deleted".
   */
  private void confirmDeleteMonth() {
    if (mFolder == null) return; // not loaded yet
    String title = DateLabels.monthYear(mFolder.getMonth(), mFolder.getYear(), Locale.getDefault());
    int count = mAdapter.getItemCount();
    String message = count == 0
        ? getString(R.string.delete_month_message_empty)
        : getResources().getQuantityString(R.plurals.delete_month_message, count, count);
    Dialogs.show(Dialogs.destructive(requireContext())
        .setTitle(getString(R.string.delete_month_title, title))
        .setMessage(message)
        .setNegativeButton(R.string.action_cancel, null)
        .setPositiveButton(R.string.action_delete, (dialog, which) -> {
          mViewModel.deleteFolder(mFolderId);
          NavHelper.postMessage(this, getString(R.string.month_deleted, title));
          NavHostFragment.findNavController(this).popBackStack();
        }));
  }

  /** Long-press menu of an entry: Edit / Delete. */
  private void showEntryMenu(@NonNull View anchor, @NonNull DiaryEntry entry) {
    PopupMenu popup = new PopupMenu(requireContext(), anchor, Gravity.END);
    popup.inflate(R.menu.menu_entry_row);
    popup.setOnMenuItemClickListener(item -> {
      if (item.getItemId() == R.id.action_edit_entry) {
        editEntry(entry);
        return true;
      } else if (item.getItemId() == R.id.action_delete_entry) {
        deleteWithUndo(entry);
        return true;
      }
      return false;
    });
    popup.show();
  }

  /** One entry card ({@code item_entry.xml}). */
  private class EntryViewHolder extends RecyclerView.ViewHolder {
    private final TextView mDay;
    private final TextView mWeekday;
    private final TextView mFullDate;
    private final TextView mTitle;
    private final TextView mPreview;
    /** Entry currently bound to this holder; read by the listeners at click time. */
    private DiaryEntry mEntry;

    EntryViewHolder(@NonNull View itemView) {
      super(itemView);
      mDay = itemView.findViewById(R.id.text_entry_day);
      mWeekday = itemView.findViewById(R.id.text_entry_weekday);
      mFullDate = itemView.findViewById(R.id.text_entry_full_date);
      mTitle = itemView.findViewById(R.id.text_entry_title);
      mPreview = itemView.findViewById(R.id.text_entry_preview);

      itemView.setOnClickListener(v -> NavHelper.navigate(DayFragment.this,
          DayFragmentDirections.viewEntryAction(mEntry.getId())));
      itemView.setOnLongClickListener(v -> {
        showEntryMenu(v, mEntry);
        return true;
      });
      // TalkBack users cannot swipe a row; offer the same actions explicitly.
      ViewCompat.addAccessibilityAction(itemView, getString(R.string.action_edit), (v, args) -> {
        editEntry(mEntry);
        return true;
      });
      ViewCompat.addAccessibilityAction(itemView, getString(R.string.action_delete), (v, args) -> {
        deleteWithUndo(mEntry);
        return true;
      });
    }

    void bind(@NonNull DiaryEntry entry) {
      mEntry = entry;
      Locale locale = Locale.getDefault();
      mDay.setText(String.valueOf(entry.getDay()));
      mWeekday.setText(DateLabels.shortWeekday(entry.getYear(), entry.getMonth(), entry.getDay(), locale));

      boolean outsideMonth = mFolder != null
          && (entry.getMonth() != mFolder.getMonth() || entry.getYear() != mFolder.getYear());
      mFullDate.setVisibility(outsideMonth ? View.VISIBLE : View.GONE);
      if (outsideMonth) {
        mFullDate.setText(DateLabels.shortDate(entry.getYear(), entry.getMonth(), entry.getDay(), locale));
      }

      String title = entry.getDesc() == null ? "" : entry.getDesc().trim();
      mTitle.setText(title.isEmpty() ? getString(R.string.entry_untitled) : title);
      String body = entry.getText() == null ? "" : entry.getText().trim();
      mPreview.setText(body);
      mPreview.setVisibility(body.isEmpty() ? View.GONE : View.VISIBLE);
    }
  }

  /** Entry list adapter; {@link DiffUtil} animates inserts, deletes (swipe/undo) and edits. */
  private class EntryListAdapter extends ListAdapter<DiaryEntry, EntryViewHolder> {
    EntryListAdapter() {
      super(new DiffUtil.ItemCallback<DiaryEntry>() {
        @Override
        public boolean areItemsTheSame(@NonNull DiaryEntry a, @NonNull DiaryEntry b) {
          return a.getId().equals(b.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull DiaryEntry a, @NonNull DiaryEntry b) {
          return a.getDay() == b.getDay() && a.getMonth() == b.getMonth() && a.getYear() == b.getYear()
              && a.getDesc().equals(b.getDesc()) && a.getText().equals(b.getText());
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
