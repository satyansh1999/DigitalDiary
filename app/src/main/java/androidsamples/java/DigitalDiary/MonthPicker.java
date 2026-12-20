package androidsamples.java.DigitalDiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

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
 * ({@link MainActivity#grp}). DB writes go through {@link AppViewModel} and run on a background thread.
 */
public class MonthPicker extends Fragment {
    private Button jan,feb,mar,apr,may,jun,jul,aug,sep,oct,nov,dec;
    private EditText mYear;
    /** Selected year and 0-based month (0 = January). */
    private int year, month;
    private UUID entryId;
    private boolean edit;
    /** Folder being edited (loaded asynchronously in edit mode) or the newly created folder. */
    private DiaryEntry mEntry;
    private AppViewModel appViewModel;

    /** Reads the Safe Args ({@code id}, {@code edit}) and creates the ViewModel. */
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        entryId = MonthPickerArgs.fromBundle(getArguments()).getId();
        edit = MonthPickerArgs.fromBundle(getArguments()).getEdit();
        // NOTE: instantiated directly instead of via ViewModelProvider, so it is not retained
        //  across configuration changes and onCleared() is never called.
        appViewModel = new AppViewModel();
    }

    /**
     * Inflates the picker, pre-fills the year field with the current year (also in edit mode,
     * i.e. it does not show the folder's existing year), and wires each month button to
     * {@link #btnClick()} with its 0-based month index.
     */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_month_picker, container, false);

        mYear = view.findViewById(R.id.month_picker_year);
        if(edit) {
            appViewModel.loadEntry(entryId);
        }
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

    /** In edit mode, observes the folder being edited so {@link #mEntry} is populated. */
    // NOTE: observes with the Activity as lifecycle owner, so the observer outlives this
    //  fragment; getViewLifecycleOwner() would be correct.
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if(edit) {
            appViewModel.getEntryLiveData().observe(requireActivity(),
                    entry -> {
                        this.mEntry = entry;
                    });
        }
    }

    /**
     * Saves the chosen year/month: updates the existing folder in edit mode, otherwise inserts a
     * new folder. Then pops back to the previous screen. The DB write is asynchronous.
     */
    // TODO: in edit mode mEntry is null until the LiveData emits; tapping a month too quickly
    //  throws a NullPointerException. Also Integer.parseInt can throw NumberFormatException for
    //  a year longer than int range (inputType="number" only restricts to digits).
    // NOTE: requireActivity().onBackPressed() is deprecated; navController.popBackStack() is the
    //  modern equivalent. Duplicate month folders (same month+year) are not prevented.
    private void btnClick(){
        // An empty year field keeps the default (current year).
        if(!mYear.getText().toString().equals(""))
            year = Integer.parseInt(mYear.getText().toString());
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
