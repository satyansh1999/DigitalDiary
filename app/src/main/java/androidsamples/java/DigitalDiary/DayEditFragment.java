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
 * {@link DatePickerFragment} reads and writes directly; they are also saved in the instance
 * state so a rotation or process death keeps the picked date.
 *
 * <p>In edit mode the Save and date buttons stay disabled until the entry has loaded, and the
 * form is filled only once, so later DB emissions don't overwrite what the user is typing.
 */
// NOTE: the entry stays in its original month folder even if the user picks a date in a
//  different month/year, so it can show up under the "wrong" folder.
public class DayEditFragment extends Fragment {
  // NOTE: TAG is a leftover name from the original "journal" template.
  private static final String TAG = "EntryDetailsFragment";
  /** Instance-state keys for the selected date. */
  private static final String STATE_DAY = "day", STATE_MONTH = "month", STATE_YEAR = "year";
  private EditText mText, mDesc;
  /** Shows the selected date as d-M-yyyy and opens the date picker when tapped. */
  private Button mEditDate;
  /** Save button; disabled in edit mode until the entry has loaded. */
  private Button mSave;
  private AppViewModel appViewModel;
  /**
   * Entry being edited (loaded async in edit mode; null until then, and replaced by each DB
   * emission) or the new, not-yet-saved entry (add mode).
   */
  private DiaryEntry mEntry;
  /** Edit mode: true once the form holds the entry's data (filled from the DB or restored from state). */
  private boolean mFormFilled;
  private boolean edit;
  private UUID group, entryId;
  /**
   * Currently selected date (month is 0-based). Static so {@link DatePickerFragment} can read
   * and set them; set to today (add mode) or the entry's date (edit mode) in
   * onViewCreated/updateUI, and restored from the instance state in {@link #onCreate}.
   */
  // NOTE: global mutable state shared between screens.
  public static int day, month, year;

  /**
   * Reads Safe Args. Edit mode: selects the entry in the shared ViewModel (loaded async).
   * Add mode: creates a fresh {@link DiaryEntry} in the given folder (not saved until Save).
   * When recreated, restores the selected date.
   */
  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setHasOptionsMenu(true);
    if (savedInstanceState != null) {
      day = savedInstanceState.getInt(STATE_DAY);
      month = savedInstanceState.getInt(STATE_MONTH);
      year = savedInstanceState.getInt(STATE_YEAR);
    }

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

  /**
   * Inflates the form; Save calls {@link #saveEntry}, the date button opens the date picker
   * dialog. In edit mode both buttons start disabled until the entry loads.
   */
  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
    View view = inflater.inflate(R.layout.fragment_day_edit, container, false);

    mText = view.findViewById(R.id.edit_text);
    mEditDate = view.findViewById(R.id.btn_entry_date);
    mDesc = view.findViewById(R.id.edit_desc);
    mSave = view.findViewById(R.id.btn_save);
    mSave.setOnClickListener(this::saveEntry);

    // The dialog's result comes back through the static day/month/year fields, not a nav result.
    mEditDate.setOnClickListener(v -> {
      NavDirections action = DayEditFragmentDirections.datePickerAction(edit);
      MainActivity.navController.navigate(action);
    });
    if (edit) setFormEnabled(false);
    return view;
  }

  /**
   * Edit mode: observes the entry (tied to the view's lifecycle). The first time it loads, the
   * form is filled from it ({@link #updateUI}); later emissions (any write to the table makes
   * Room re-emit) only refresh {@link #mEntry}, so they don't overwrite what the user is typing.
   * When the view is being restored, the EditTexts and date keep their saved state instead.
   * Add mode: defaults the date to today (month is 0-based, shown +1), unless restoring.
   */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    if (savedInstanceState != null) {
      // The EditTexts restore their own text; the date comes from the restored static fields.
      showDate();
    }
    if(edit) {
      mFormFilled = savedInstanceState != null;
      appViewModel.getEntryLiveData().observe(getViewLifecycleOwner(),
              entry -> {
                this.mEntry = entry;
                if (entry != null && !mFormFilled) {
                  updateUI();
                  mFormFilled = true;
                }
                // Disabled again if the entry disappears (e.g. deleted elsewhere).
                setFormEnabled(entry != null);
              });
    }
    else if (savedInstanceState == null) {
      Calendar cal = Calendar.getInstance();
      day = cal.get(Calendar.DAY_OF_MONTH);
      month = cal.get(Calendar.MONTH);
      year = cal.get(Calendar.YEAR);
      showDate();
    }
  }

  /** Saves the selected date (the static fields) so it survives rotation and process death. */
  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putInt(STATE_DAY, day);
    outState.putInt(STATE_MONTH, month);
    outState.putInt(STATE_YEAR, year);
  }

  @Override
  public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
    super.onCreateOptionsMenu(menu, inflater);
    inflater.inflate(R.menu.fragment_entry_detail, menu);
  }

  /**
   * "Delete" menu item. Edit mode: confirms, deletes the entry (async) and goes back to the
   * folder's entry list ({@link DayFragment}), skipping the now-deleted entry's
   * {@link DayViewFragment}; ignored until the entry has loaded. Add mode: nothing was saved yet,
   * so it just goes back (discarding the draft).
   */
  @Override
  public boolean onOptionsItemSelected(@NonNull MenuItem item) {
    if (item.getItemId() == R.id.menu_delete_entry) {
      Log.d(TAG, "Delete button clicked");
      if(edit) {
        if (mEntry == null) {
          Log.d(TAG, "Entry not loaded yet; ignoring delete");
          return true;
        }
        AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
        alert.setTitle("Delete Journal Entry");
        alert.setMessage("Are you sure you want to delete?");
        alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
          appViewModel.delete(mEntry);
          Toast.makeText(getContext(), "Item deleted", Toast.LENGTH_SHORT).show();
          MainActivity.navController.popBackStack(R.id.DayFragment, false);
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
    showDate();
  }

  /** Shows the static date fields on the date button as d-M-yyyy (month shown 1-based). */
  private void showDate() {
    mEditDate.setText(day+"-"+(month+1)+"-"+year);
  }

  /** Enables/disables the Save and date buttons (edit mode: only once the entry has loaded). */
  private void setFormEnabled(boolean enabled) {
    mSave.setEnabled(enabled);
    mEditDate.setEnabled(enabled);
  }

  /**
   * Save button: copies the form and the static date into {@link #mEntry}, then updates
   * (edit mode) or inserts (add mode) it asynchronously and navigates back. Ignored if the
   * entry has not loaded yet (the button is also disabled then).
   */
  private void saveEntry(View v) {
    Log.d(TAG, "Save button clicked");
    if (mEntry == null) return;
    mEntry.setText(mText.getText().toString());
    mEntry.setDesc(mDesc.getText().toString());
    mEntry.setDay(day);
    mEntry.setMonth(month);
    mEntry.setYear(year);
    if (edit) appViewModel.update(mEntry);
    else appViewModel.insert(mEntry);
    Toast.makeText(getContext(), edit ? "Entry updated" : "Item added", Toast.LENGTH_SHORT).show();
    requireActivity().onBackPressed();
  }
}
