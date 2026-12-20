package androidsamples.java.DigitalDiary;

import android.app.AlertDialog;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavDirections;

import java.util.Calendar;
import java.util.UUID;

/**
 * Create/edit screen for a single day entry: description, body text, and a date button that
 * opens {@link DatePickerFragment}. Save writes to the DB and pops back; the "Delete" menu item
 * deletes the entry (edit mode) or just discards the draft (add mode).
 *
 * <p>Instances are created by the Navigation component (there is no {@code newInstance}
 * factory). Safe Args (see nav_graph.xml):
 * <ul>
 *   <li>{@code entryId} - entry to edit; ignored in add mode (a new id is generated).</li>
 *   <li>{@code edit} - {@code true} when coming from {@link DayViewFragment}, {@code false} when
 *       coming from {@link DayFragment}'s FAB.</li>
 *   <li>{@code group} - id of the month folder the entry belongs to.</li>
 * </ul>
 *
 * <p>Uses the <b>Activity-scoped</b> {@link AppViewModel} shared with {@link DayViewFragment}.
 * The chosen date lives in the static fields {@link #day}/{@link #month}/{@link #year}, which
 * {@link DatePickerFragment} writes to directly.
 */
// NOTE: the entry stays in its original month folder even if the user picks a date in a
//  different month/year, so it can show up under the "wrong" folder.
public class DayEditFragment extends Fragment {
  // NOTE: TAG is a leftover name from the original "journal" template.
  private static final String TAG = "EntryDetailsFragment";
  private EditText mText, mDesc;
  /** Shows the selected date as d-M-yyyy and opens the date picker when tapped. */
  private Button mEditDate;
  private AppViewModel appViewModel;
  /** Entry being edited (loaded async in edit mode) or the new, not-yet-saved entry (add mode). */
  private DiaryEntry mEntry;
  private boolean edit;
  private UUID group, entryId;
  /**
   * Currently selected date (month is 0-based). Static so {@link DatePickerFragment} can set
   * them; set to today (add mode) or the entry's date (edit mode) in onViewCreated/updateUI.
   */
  // NOTE: global mutable state shared between screens; not saved across process death, and
  //  reset to today on configuration change in add mode (losing a picked date).
  public static int day, month, year;

  /**
   * Reads Safe Args. Edit mode: selects the entry in the shared ViewModel (loaded async).
   * Add mode: creates a fresh {@link DiaryEntry} in the given folder (not saved until Save).
   */
  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setHasOptionsMenu(true);

    appViewModel = new ViewModelProvider(requireActivity()).get(AppViewModel.class);

    entryId = DayEditFragmentArgs.fromBundle(getArguments()).getEntryId();
    edit = DayEditFragmentArgs.fromBundle(getArguments()).getEdit();
    group = DayEditFragmentArgs.fromBundle(getArguments()).getGroup();
    Log.d(TAG, "Loading entry: " + entryId);

    if(edit) appViewModel.loadEntry(entryId);
    else {
      mEntry = new DiaryEntry();
      entryId = mEntry.getUid();
      mEntry.setGroup(group);
    }
  }

  /** Inflates the form; Save calls {@link #saveEntry}, the date button opens the date picker dialog. */
  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
    View view = inflater.inflate(R.layout.fragment_day_edit, container, false);

    mText = view.findViewById(R.id.edit_text);
    mEditDate = view.findViewById(R.id.btn_entry_date);
    mDesc = view.findViewById(R.id.edit_desc);
    view.findViewById(R.id.btn_save).setOnClickListener(this::saveEntry);

    // The dialog's result comes back through the static day/month/year fields, not a nav result.
    mEditDate.setOnClickListener(v -> {
      NavDirections action = DayEditFragmentDirections.datePickerAction(edit);
      MainActivity.navController.navigate(action);
    });
    return view;
  }

  /**
   * Edit mode: observes the entry and fills the form when it loads. Add mode: defaults the date
   * to today (month is 0-based, shown +1).
   */
  // TODO: in edit mode the observer uses requireActivity() as owner and stays alive after this
  //  screen closes; because the ViewModel is shared, it keeps calling updateUI() (and replacing
  //  mEntry) on later loadEntry() calls. Every DB emission also overwrites unsaved edits in the
  //  form. Use getViewLifecycleOwner() and only fill the form once.
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    if(edit) {
      appViewModel.getEntryLiveData().observe(requireActivity(),
              entry -> {
                this.mEntry = entry;
                if (entry != null) updateUI();
              });
    }
    else{
      Calendar cal = Calendar.getInstance();
      day = cal.get(Calendar.DAY_OF_MONTH);
      month = cal.get(Calendar.MONTH);
      year = cal.get(Calendar.YEAR);
      mEditDate.setText(day+"-"+(month+1)+"-"+year);
    }
  }

  @Override
  public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
    super.onCreateOptionsMenu(menu, inflater);
    inflater.inflate(R.menu.fragment_entry_detail, menu);
  }

  /**
   * "Delete" menu item. Edit mode: confirms, deletes the entry (async) and goes back.
   * Add mode: nothing was saved yet, so it just goes back (discarding the draft).
   */
  // NOTE: after deleting in edit mode, onBackPressed returns to DayViewFragment, which then
  //  shows a now-deleted entry (its LiveData emits null and the old text stays on screen).
  @Override
  public boolean onOptionsItemSelected(@NonNull MenuItem item) {
    if (item.getItemId() == R.id.menu_delete_entry) {
      Log.d(TAG, "Delete button clicked");
      if(edit) {
        AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
        alert.setTitle("Delete Journal Entry");
        alert.setMessage("Are you sure you want to delete?");
        alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
          appViewModel.delete(mEntry);
          Toast.makeText(getContext(), "Item deleted", Toast.LENGTH_SHORT).show();
          requireActivity().onBackPressed();
        });
        alert.setNegativeButton(android.R.string.no, (dialog, which) -> dialog.dismiss());
        alert.show();
      }
      if(!edit)
        requireActivity().onBackPressed();
    }
    return super.onOptionsItemSelected(item);
  }

  /** Fills the form from {@link #mEntry} and copies its date into the static date fields. */
  private void updateUI() {
    mText.setText(mEntry.getText());
    mDesc.setText(mEntry.getDesc());
    year = mEntry.getYear();
    month = mEntry.getMonth();
    day = mEntry.getDay();
    mEditDate.setText(day+"-"+(month+1)+"-"+year);
  }

  /**
   * Save button: copies the form and the static date into {@link #mEntry}, then updates
   * (edit mode) or inserts (add mode) it asynchronously and navigates back.
   */
  // TODO: in edit mode mEntry is null until the LiveData emits, so tapping Save very quickly
  //  throws a NullPointerException. The toast says "Item added" even when updating.
  private void saveEntry(View v) {
    Log.d(TAG, "Save button clicked");
    mEntry.setText(mText.getText().toString());
    mEntry.setDesc(mDesc.getText().toString());
    mEntry.setDay(day);
    mEntry.setMonth(month);
    mEntry.setYear(year);
    if (edit) appViewModel.update(mEntry);
    else appViewModel.insert(mEntry);
    Toast.makeText(getContext(), "Item added", Toast.LENGTH_SHORT).show();
    requireActivity().onBackPressed();
  }
}
