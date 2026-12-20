package androidsamples.java.DigitalDiary;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavDirections;

import java.util.UUID;

/**
 * Read-only view of a single day entry (date header, description and full text), with an
 * "Edit" menu action that opens {@link DayEditFragment}.
 *
 * <p>Reached from {@link DayFragment} (via {@link MainActivity#onEntrySelected}) with the Safe
 * Args argument {@code id}. Uses the <b>Activity-scoped</b> {@link AppViewModel}, shared with
 * {@link DayEditFragment}, so the selected entry id survives the hop to the edit screen and the
 * view refreshes automatically when the edit is saved (Room LiveData re-emits).
 */
public class DayViewFragment extends Fragment {
    private static final String TAG = "DayViewFragment";
    /** mTitle = day number, mTitle2 = ordinal suffix ("st"/"nd"/...), mTitle3 = "Month, Year". */
    private TextView mText, mDesc, mTitle, mTitle2, mTitle3;
    private AppViewModel appViewModel;
    /** Latest copy of the entry from the DB; null until loaded (or after deletion). */
    private DiaryEntry mEntry;
    private UUID entryId;

    /** Reads the {@code id} argument and selects that entry in the shared ViewModel. */
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);

        appViewModel = new ViewModelProvider(requireActivity()).get(AppViewModel.class);
        entryId = DayViewFragmentArgs.fromBundle(getArguments()).getId();
        Log.d(TAG, "Loading entry: " + entryId);
        appViewModel.loadEntry(entryId);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_day_view, container, false);
        mText = view.findViewById(R.id.diary_item_view_text);
        mDesc = view.findViewById(R.id.diary_item_view_desc);
        mTitle = view.findViewById(R.id.diary_item_view_title);
        mTitle2 = view.findViewById(R.id.diary_item_view_title2);
        mTitle3 = view.findViewById(R.id.diary_item_view_title3);
        return view;
    }

    /** Observes the selected entry and redraws whenever it changes in the DB. */
    // TODO: observing with requireActivity() keeps this observer alive after the fragment's
    //  view is destroyed; since the ViewModel is Activity-scoped, a later loadEntry() from
    //  another screen will call updateUI() on stale views. Use getViewLifecycleOwner().
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        appViewModel.getEntryLiveData().observe(requireActivity(),
                entry -> {
                    this.mEntry = entry;
                    if (entry != null) updateUI();
                });
    }

    @Override
    public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        inflater.inflate(R.menu.fragment_day_view, menu);
    }

    /**
     * "Edit" menu item: opens {@link DayEditFragment} in edit mode with Safe Args
     * {@code (entryId, edit = true, group = this entry's folder)}.
     */
    // NOTE: NPE if tapped before the entry has loaded (mEntry still null).
    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.menu_edit_entry) {
            Log.d(TAG, "Edit button clicked");
            NavDirections action = DayViewFragmentDirections.actionDayViewFragmentToDayEditFragment(entryId, true, mEntry.getGroup());
            MainActivity.navController.navigate(action);
        }
        return super.onOptionsItemSelected(item);
    }

    /** Copies {@link #mEntry} into the text views (day, ordinal suffix, "Month, Year", desc, text). */
    private void updateUI() {
        mText.setText(mEntry.getText());
        mDesc.setText(mEntry.getDesc());
        mTitle.setText(String.valueOf(mEntry.getDay()));
        mTitle2.setText(MainActivity.getSuperscript(mEntry.getDay()));
        mTitle3.setText(MainActivity.getMonthYear(mEntry.getMonth(),mEntry.getYear()));
    }
}
