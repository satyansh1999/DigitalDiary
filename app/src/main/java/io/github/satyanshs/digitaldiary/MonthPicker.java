package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import java.util.Calendar;
import java.util.UUID;

/**
 * Screen for creating or editing a <b>month folder</b>: a year field plus twelve month buttons.
 * Tapping a month immediately saves and navigates back to {@link MonthFragment}.
 *
 * <p>Reached via nav_graph action {@code monthAddedAction} with Safe Args:
 * <ul>
 *   <li>{@code id} - the folder's {@link DiaryEntry} id (only used when editing; a random,
 *       unused UUID when adding).</li>
 *   <li>{@code edit} - {@code true} to update the existing folder, {@code false} to insert a new one.</li>
 * </ul>
 *
 * <p>A new folder is a {@link DiaryEntry} whose group is left at the default sentinel
 * ({@link DiaryEntry#FOLDER_GROUP}). DB writes go through a fragment-scoped {@link AppViewModel} and run
 * on a background thread.
 */
public class MonthPicker extends Fragment {
    private Button jan,feb,mar,apr,may,jun,jul,aug,sep,oct,nov,dec;
    private EditText mYear;
    /** Selected year and 0-based month (0 = January). */
    private int year, month;
    private UUID entryId;
    private boolean edit;
    /**
     * Folder being edited (loaded asynchronously in edit mode; null until then) or the newly
     * created folder.
     */
    private DiaryEntry mEntry;
    /** Edit mode: true once the year field shows the folder's year (or was restored from state). */
    private boolean yearShown;
    private AppViewModel appViewModel;

    /**
     * Reads the Safe Args ({@code id}, {@code edit}), gets the ViewModel and, in edit mode,
     * selects the folder to load.
     */
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        entryId = MonthPickerArgs.fromBundle(getArguments()).getId();
        edit = MonthPickerArgs.fromBundle(getArguments()).getEdit();
        // Fragment-scoped, like MonthFragment and DayFragment: its selected entry must not
        // interfere with the Activity-scoped instance shared by DayViewFragment/DayEditFragment.
        appViewModel = new ViewModelProvider(this).get(AppViewModel.class);
        if(edit) {
            appViewModel.loadEntry(entryId);
        }
    }

    /**
     * Inflates the picker, pre-fills the year field with the current year (in edit mode it is
     * replaced with the folder's year once the folder loads, see {@link #onViewCreated}), and
     * wires each month button to {@link #btnClick()} with its 0-based month index.
     */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_month_picker, container, false);

        mYear = view.findViewById(R.id.month_picker_year);
        year = Calendar.getInstance().get(Calendar.YEAR);
        mYear.setText(String.valueOf(year));

        jan = view.findViewById(R.id.btn_jan);
        feb = view.findViewById(R.id.btn_feb);
        mar = view.findViewById(R.id.btn_mar);
        apr = view.findViewById(R.id.btn_apr);
        may = view.findViewById(R.id.btn_may);
        jun = view.findViewById(R.id.btn_jun);
        jul = view.findViewById(R.id.btn_jul);
        aug = view.findViewById(R.id.btn_aug);
        sep = view.findViewById(R.id.btn_sep);
        oct = view.findViewById(R.id.btn_oct);
        nov = view.findViewById(R.id.btn_nov);
        dec = view.findViewById(R.id.btn_dec);

        jan.setOnClickListener(v -> {
            month = 0;
            btnClick();
        });
        feb.setOnClickListener(v -> {
            month = 1;
            btnClick();
        });
        mar.setOnClickListener(v -> {
            month = 2;
            btnClick();
        });
        apr.setOnClickListener(v -> {
            month = 3;
            btnClick();
        });
        may.setOnClickListener(v -> {
            month = 4;
            btnClick();
        });
        jun.setOnClickListener(v -> {
            month = 5;
            btnClick();
        });
        jul.setOnClickListener(v -> {
            month = 6;
            btnClick();
        });
        aug.setOnClickListener(v -> {
            month = 7;
            btnClick();
        });
        sep.setOnClickListener(v -> {
            month = 8;
            btnClick();
        });
        oct.setOnClickListener(v -> {
            month = 9;
            btnClick();
        });
        nov.setOnClickListener(v -> {
            month = 10;
            btnClick();
        });
        dec.setOnClickListener(v -> {
            month = 11;
            btnClick();
        });
        return view;
    }

    /**
     * In edit mode, observes the folder being edited so {@link #mEntry} is populated, and shows
     * the folder's year the first time it loads (unless the view is being restored, in which case
     * the year field keeps what the user typed). The observer is tied to the view's lifecycle.
     */
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if(edit) {
            yearShown = savedInstanceState != null;
            appViewModel.getEntryLiveData().observe(getViewLifecycleOwner(),
                    entry -> {
                        this.mEntry = entry;
                        if (entry != null && !yearShown) {
                            year = entry.getYear();
                            mYear.setText(String.valueOf(year));
                            yearShown = true;
                        }
                    });
        }
    }

    /**
     * Saves the chosen year/month: updates the existing folder in edit mode, otherwise inserts a
     * new folder. Then pops back to the previous screen. The DB write is asynchronous.
     *
     * <p>Ignored in edit mode until the folder has loaded ({@link #mEntry} is still null). A year
     * that is not a valid number (e.g. too many digits for an int) shows a toast instead.
     */
    // NOTE: requireActivity().onBackPressed() is deprecated; navController.popBackStack() is the
    //  modern equivalent. Duplicate month folders (same month+year) are not prevented.
    private void btnClick(){
        if(edit && mEntry == null) return; // folder not loaded yet
        // An empty year field keeps the default (current year, or the folder's year in edit mode).
        if(!mYear.getText().toString().equals("")) {
            try {
                year = Integer.parseInt(mYear.getText().toString());
                // Same range DiaryBackup accepts on import, so every folder can be restored.
                if (year < 1 || year > 9999) throw new NumberFormatException("out of range");
            } catch (NumberFormatException e) {
                Toast.makeText(getContext(), "Enter a valid year", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        if(edit) {
            mEntry.setYear(year);
            mEntry.setMonth(month);
            appViewModel.update(mEntry);
        }
        else{
            // Default group is the month-folder sentinel, which makes this row a folder.
            mEntry = new DiaryEntry();
            mEntry.setYear(year);
            mEntry.setMonth(month);
            appViewModel.insert(mEntry);
        }
        requireActivity().onBackPressed();
    }
}
