package androidsamples.java.DigitalDiary;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavDirections;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Lists the day entries inside one month folder, oldest first, with a FAB to add an entry and
 * an options-menu action to delete the whole folder.
 *
 * <p>Reached from {@link MonthFragment} via nav_graph action {@code groupSelectedAction} with
 * the Safe Args argument {@code group} (the folder's {@link DiaryEntry} id). Navigates to
 * {@link DayViewFragment} through {@link Callbacks} (implemented by {@link MainActivity}) and to
 * {@link DayEditFragment} through the static {@link MainActivity#navController}.
 *
 * <p>Uses a fragment-scoped {@link AppViewModel}: {@code loadEntry(group)} loads the folder row
 * itself (for the "Month, Year" header) while {@code getAllEntriesOfGroup(group)} supplies the
 * list.
 */
public class DayFragment extends Fragment {
  // NOTE: TAG is a leftover name from the original "journal" template.
  private static final String TAG = "EntryListFragment";
  private AppViewModel mAppViewModel;
  /** The host Activity, set in {@link #onAttach} and cleared in {@link #onDetach}. */
  private Callbacks mCallbacks = null;
  /** Id of the month folder being shown (Safe Args {@code group}). */
  private UUID group;
  /** Header showing the folder's "Month, Year". */
  private TextView tv;
  /** The month-folder row itself (not a day entry); null until its LiveData emits. */
  private DiaryEntry mEntry;
  /** Adapter of the entry list; created with the view in {@link #onCreateView}. */
  private EntryListAdapter mAdapter;

  /**
   * Reads the required {@code group} argument and selects the folder row in the ViewModel.
   * Throws if the fragment is created without arguments (see DayEditFragmentTest).
   */
  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setHasOptionsMenu(true);
    mAppViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    group = DayFragmentArgs.fromBundle(getArguments()).getGroup();
    mAppViewModel.loadEntry(group);
  }

  /** Inflates the list and wires the "add entry" FAB. Data is observed in {@link #onViewCreated}. */
  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
    View view = inflater.inflate(R.layout.fragment_day, container, false);

    tv = view.findViewById(R.id.txt_grp);

    FloatingActionButton fab = view.findViewById(R.id.btn_add_day);
    fab.setOnClickListener(this::addNewEntry);

    RecyclerView entriesList = view.findViewById(R.id.recyclerView);
    entriesList.setLayoutManager(new LinearLayoutManager(getActivity()));
    mAdapter = new EntryListAdapter(getActivity());
    entriesList.setAdapter(mAdapter);
    return view;
  }

  /**
   * Observes this folder's entries (fills the list) and the folder row itself (header shows its
   * "Month, Year"). Both observers are tied to the view's lifecycle, so they are removed when
   * the view is destroyed (e.g. when navigating to another screen).
   */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mAppViewModel.getAllEntriesOfGroup(group).observe(getViewLifecycleOwner(), mAdapter::setEntries);
    mAppViewModel.getEntryLiveData().observe(getViewLifecycleOwner(),
            entry -> {
              this.mEntry = entry;
              if(entry != null) tv.setText(MainActivity.getMonthYear(mEntry.getMonth(), mEntry.getYear()));
            });
  }

  /**
   * FAB handler: opens {@link DayEditFragment} in "add" mode for this folder. The random
   * {@code entryId} is a placeholder; DayEditFragment replaces it with the new entry's own id.
   */
  public void addNewEntry(View view) {
    NavDirections action = DayFragmentDirections.addEntryAction(UUID.randomUUID(), false, group);
    MainActivity.navController.navigate(action);
  }

  /** Captures the host as {@link Callbacks}; throws ClassCastException if it is not one. */
  @Override
  public void onAttach(@NonNull Context context) {
    super.onAttach(context);
    mCallbacks = (Callbacks) context;
  }

  @Override
  public void onDetach() {
    super.onDetach();
    mCallbacks = null;
  }

  @Override
  public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
    super.onCreateOptionsMenu(menu, inflater);
    inflater.inflate(R.menu.fragment_entry_list, menu);
  }

  /**
   * "Delete" menu item: confirms, then deletes this folder and every entry in it (async), and
   * navigates back to the folder list. Ignored until the folder row has loaded ({@link #mEntry}
   * is still null), because the confirmation message needs its month and year.
   */
  @Override
  public boolean onOptionsItemSelected(@NonNull MenuItem item) {
    if (item.getItemId() == R.id.menu_delete_group) {
      Log.d(TAG, "Group Delete button clicked");
      if (mEntry == null) {
        Log.d(TAG, "Folder not loaded yet; ignoring delete");
        return true;
      }

      AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
      alert.setTitle("Delete Folder");
      alert.setMessage("Are you sure you want to delete " + MainActivity.getMonthYear(mEntry.getMonth(),mEntry.getYear()) + "?");
      alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
        mAppViewModel.deleteGroup(group);
        Toast.makeText(getContext(), group + " deleted", Toast.LENGTH_SHORT).show();
        requireActivity().onBackPressed();
      });
      alert.setNegativeButton(android.R.string.no, (dialog, which) -> dialog.dismiss());
      alert.show();
    }
    return super.onOptionsItemSelected(item);
  }

  /** Navigation callback implemented by the host Activity ({@link MainActivity}). */
  interface Callbacks {
    /** Open {@link DayViewFragment} for the day entry with this id. */
    void onEntrySelected(UUID id);
  }

  /**
   * One row of the entry list ({@code fragment_entry.xml}): day number + ordinal suffix,
   * "Month, Year", a truncated description and body, and a delete button. Tapping the row opens
   * the entry. Non-static inner class so it can use the fragment's ViewModel and callbacks.
   */
  private class EntryViewHolder extends RecyclerView.ViewHolder {
    /** Entry currently bound to this holder (shadows the outer fragment's folder {@code mEntry}). */
    private DiaryEntry mEntry;
    private final TextView mTxtTitle;
    private final TextView mSuper;
    private final TextView mMonthYear;
    private final TextView mDesc;
    private final TextView mText;
    private final LinearLayout mDel;

    /** Listeners are set once here and read {@link #mEntry} at click time. */
    public EntryViewHolder(@NonNull View itemView) {
      super(itemView);

      mTxtTitle = itemView.findViewById(R.id.diary_item_title);
      mSuper = itemView.findViewById(R.id.diary_item_title2);
      mMonthYear = itemView.findViewById(R.id.diary_item_title3);
      mDesc = itemView.findViewById(R.id.diary_item_desc);
      mText = itemView.findViewById(R.id.diary_item_text);
      mDel = itemView.findViewById(R.id.diary_item_delete);

      itemView.setOnClickListener(this::launchJournalEntryFragment);
      mDel.setOnClickListener(this:: deleteView);
    }

    /** Opens the read-only view of this entry via the host Activity. */
    private void launchJournalEntryFragment(View v) {
      mCallbacks.onEntrySelected(mEntry.getUid());
    }

    /** Confirms, then deletes this single entry (async). */
    private void deleteView(View v) {
      AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
      alert.setTitle("Delete Journal Entry");
      alert.setMessage("Are you sure you want to delete?");
      alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
        mAppViewModel.delete(mEntry);
        Toast.makeText(getContext(), "Item deleted", Toast.LENGTH_SHORT).show();
      });
      alert.setNegativeButton(android.R.string.no, (dialog, which) -> dialog.dismiss());
      alert.show();
    }

    /** Shows {@code entry}; description is truncated to 100 chars and body to 350 chars, with "...". */
    @SuppressLint("SetTextI18n")
    void bind(DiaryEntry entry) {
      mEntry = entry;
      this.mTxtTitle.setText(String.valueOf(mEntry.getDay()));
      this.mSuper.setText(MainActivity.getSuperscript(mEntry.getDay()));
      this.mMonthYear.setText(MainActivity.getMonthYear(mEntry.getMonth(),mEntry.getYear()));
      String desc = mEntry.getDesc();
      String text = mEntry.getText();
      if(desc.length() > 100) this.mDesc.setText(mEntry.getDesc().substring(0,100)+"...");
      else this.mDesc.setText(mEntry.getDesc());
      if(text.length() > 350) this.mText.setText(mEntry.getText().substring(0,350)+"...");
      else this.mText.setText(mEntry.getText());
    }
  }

  /** RecyclerView adapter over this folder's day entries; fed by the LiveData observer in {@link #onViewCreated}. */
  private class EntryListAdapter extends RecyclerView.Adapter<EntryViewHolder> {
    private final LayoutInflater mInflater;
    private List<DiaryEntry> mEntries;

    public EntryListAdapter(Context context) {
      mInflater = LayoutInflater.from(context);
    }

    @NonNull
    @Override
    public EntryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      View itemView = mInflater.inflate(R.layout.fragment_entry, parent, false);
      return new EntryViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull EntryViewHolder holder, int position) {
      if (mEntries != null) {
        DiaryEntry current = mEntries.get(position);
        holder.bind(current);
      }
    }

    @Override
    public int getItemCount() {
      return (mEntries == null) ? 0 : mEntries.size();
    }

    /**
     * Replaces the data with {@code entries}, sorted in place oldest-first, and redraws the
     * whole list (no DiffUtil, hence the lint suppression).
     */
    @SuppressLint("NotifyDataSetChanged")
    public void setEntries(List<DiaryEntry> entries) {
      mEntries = entries;
      Collections.sort(mEntries,new entryCompare());
      notifyDataSetChanged();
    }
  }
}
