package androidsamples.java.DigitalDiary;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavDirections;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.opencsv.CSVReader;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Home screen (nav_graph start destination): the list of <b>month folders</b>, plus the
 * options menu for Export / Import / Delete-all.
 *
 * <p>Collaborators:
 * <ul>
 *   <li>{@link AppViewModel} (fragment-scoped) for folder data and all DB writes.</li>
 *   <li>The host Activity ({@link MainActivity}) via {@link GroupCallbacks} for navigation to
 *       {@link MonthPicker} (add folder) and {@link DayFragment} (open folder). The per-row edit
 *       button instead navigates directly through the static {@link MainActivity#navController}.</li>
 *   <li>Inner {@link EntryListAdapter}/{@link EntryViewHolder} render one row per folder,
 *       sorted oldest-first by {@link entryCompare}.</li>
 * </ul>
 *
 * <p><b>Backup file:</b> {@code <external storage root>/DigitalDiary/diary.csv}. See
 * {@link #exportCSV()} for the format. Access needs "All files access"
 * ({@code MANAGE_EXTERNAL_STORAGE}) on Android 11+ or READ/WRITE_EXTERNAL_STORAGE below that.
 */
public class MonthFragment extends Fragment{
    private static final String TAG = "MonthFragment";
    private AppViewModel mAppViewModel;
    /** The host Activity, set in {@link #onAttach} and cleared in {@link #onDetach}. */
    private GroupCallbacks mCallbacks = null;
    /** Launches the system "All files access" settings screen (Android 11+). */
    private ActivityResultLauncher<Intent> activityResultLauncher;
    /** Request code for the legacy runtime permission dialog (Android 10 and below). */
    private static final int STORAGE_REQUEST_CODE = 1;
    private String[] storagePermissions;

    /**
     * Enables the options menu, creates the fragment-scoped ViewModel, and registers the
     * Activity-result launcher used for the Android 11+ storage permission flow. (Launchers must
     * be registered before the fragment is STARTED, hence here rather than on click.)
     */
    // NOTE: the @SuppressLint below is orphaned (its field was removed), so it now applies to
    //  onCreate() and does nothing useful. Safe to delete.
    @SuppressLint("StaticFieldLeak")

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG,"onCreate");
        setHasOptionsMenu(true);
        mAppViewModel = new ViewModelProvider(this).get(AppViewModel.class);
        storagePermissions = new String[]{
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
        };
        // Called when the user returns from the "All files access" settings screen. It only
        // shows a toast; the user has to tap Export/Import again afterwards.
        // NOTE: that settings screen normally returns RESULT_CANCELED, so this RESULT_OK branch
        //  rarely runs. Checking isExternalStorageManager() regardless of the result code would
        //  be more reliable.
        activityResultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                new ActivityResultCallback<ActivityResult>() {
                    @Override
                    public void onActivityResult(ActivityResult result) {
                        if( result.getResultCode() == Activity.RESULT_OK ){
                            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.R){
                                if(Environment.isExternalStorageManager()){
                                    Toast.makeText(requireContext(), "Permission Granted", Toast.LENGTH_SHORT).show();
                                }
                                else {
                                    Toast.makeText(requireContext(), "Storage Permission Required...", Toast.LENGTH_SHORT).show();
                                }
                            }
                        }
                    }
                });
    }

    /** Inflates the folder list, wires the "add month" FAB, and starts observing all folders. */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_month, container, false);

        FloatingActionButton fab = view.findViewById(R.id.btn_add_month);
        fab.setOnClickListener(this::addNewMonth);

        RecyclerView entriesList = view.findViewById(R.id.recyclerViewGroups);
        entriesList.setLayoutManager(new LinearLayoutManager(getActivity()));
        EntryListAdapter adapter = new EntryListAdapter(getActivity());
        entriesList.setAdapter(adapter);

        // TODO: observing with requireActivity() as the lifecycle owner adds a new observer
        //  every time this view is recreated (e.g. on returning from DayFragment), and old
        //  observers keep updating adapters of destroyed views until the Activity dies.
        //  Use getViewLifecycleOwner() instead.
        mAppViewModel.getAllGroups().observe(requireActivity(), adapter::setEntries);
        return view;
    }

    /** FAB handler: asks the host to open {@link MonthPicker} in "add" mode with a throwaway id. */
    public void addNewMonth(View view) {
        mCallbacks.onMonthAdded(UUID.randomUUID(), false);
    }

    /** Captures the host as {@link GroupCallbacks}; throws ClassCastException if it is not one. */
    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        mCallbacks = (GroupCallbacks) context;
    }

    @Override
    public void onDetach() {
        super.onDetach();
        mCallbacks = null;
    }

    // NOTE: setHasOptionsMenu/onCreateOptionsMenu/onOptionsItemSelected are deprecated in
    //  favour of MenuProvider (requireActivity().addMenuProvider(...)).
    @Override
    public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        inflater.inflate(R.menu.fragment_months_list, menu);
    }

    /**
     * Handles the overflow menu. Export and Import show a confirmation dialog, then either run
     * immediately (if storage access is already granted) or start the permission flow - in the
     * latter case the user must tap the menu item again after granting.
     */
    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.backup) {
            Log.d(TAG, "Export Data button clicked");
            AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
            alert.setTitle("Export data");
            // TODO: wrong message copied from another app: the file is actually
            //  DigitalDiary/diary.csv, not expenses.csv in a ManageExpenses folder.
            alert.setMessage("Are you sure you want to export data? The data will be saved in expenses.csv file in ManageExpenses folder.");
            alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
                if(checkStoragePermission()) {
                    exportCSV();
                }
                else {
                    requestStoragePermission();
                }
            });
            alert.setNegativeButton(android.R.string.no, (dialog, which) -> dialog.dismiss());
            alert.show();
        }
        else if (item.getItemId() == R.id.restore) {
            Log.d(TAG, "Import Data button clicked");
            AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
            // TODO: title should be "Import data", and the message should name
            //  DigitalDiary/diary.csv (not expenses.csv / ManageExpenses).
            alert.setTitle("Export data");
            alert.setMessage("Are you sure you want to import data from expenses.csv file in ManageExpenses folder? You will not loose your current data.");
            alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
                if(checkStoragePermission()) {
                    importCSV();
                }
                else {
                    requestStoragePermission();
                }
            });
            alert.setNegativeButton(android.R.string.no, (dialog, which) -> dialog.dismiss());
            alert.show();
        }
        else if (item.getItemId() == R.id.menu_delete_all) {
            deleteAll();
        }
        return super.onOptionsItemSelected(item);
    }

    /** Confirms, then deletes every folder and entry (async DB write, irreversible). */
    private void deleteAll() {
        Log.d(TAG, "Delete Data button clicked");
        AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
        alert.setTitle("Delete all data");
        alert.setMessage("Are you sure you want to delete all the data that you currently have?");
        alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
            mAppViewModel.deleteAll();
            Toast.makeText(getContext(), "Data deleted", Toast.LENGTH_SHORT).show();
        });
        alert.setNegativeButton(android.R.string.no, (dialog, which) -> dialog.dismiss());
        alert.show();
    }

    /**
     * Reads {@code <external storage root>/DigitalDiary/diary.csv} (as written by
     * {@link #exportCSV()}) and inserts every record it contains, keeping the original ids
     * and group links so folders and their entries stay connected.
     *
     * <p>Parsing: opencsv's {@link CSVReader} reads the file line by line and the fields of each
     * line are re-joined with "," (and lines with "\n") to rebuild the raw text, which is then
     * split on the {@code ==>>} delimiter. Tokens are consumed seven at a time in export order
     * (day, month, year, id, group, desc, text). The final token is the empty remainder after
     * the last delimiter, hence {@code tokens.length - 1}.
     *
     * <p>Runs on the main thread (file I/O); inserts are queued on the repository's background
     * executor. Any exception is shown as a toast.
     */
    // TODO: fragile/buggy import:
    //  - inserts use the default ABORT conflict strategy, so importing rows that already exist
    //    (e.g. re-importing the same backup) throws on the DB executor thread and crashes the
    //    app, despite the dialog promising "You will not loose your current data";
    //  - routing the text through a CSV parser mangles entries containing double quotes, and
    //    any entry containing "==>>" shifts every following field;
    //  - a malformed file can fail halfway, leaving a partial import;
    //  - CSVReader is never closed (resource leak); file I/O runs on the main thread.
    //  A real CSV/JSON format written and read with the same library would fix most of this.
    private void importCSV() {
        File file = new File(Environment.getExternalStorageDirectory() + "/DigitalDiary/diary.csv");
        if(!file.exists()) {
            Toast.makeText(getContext(), "CSV file not found. Rename your file to diary.csv and place it in DigitalDiary folder.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            CSVReader reader = new CSVReader(new FileReader(file.getAbsolutePath()));
            String[] nextLine;
            StringBuilder text;
            String fileText = "";
            text = new StringBuilder();
            // Rebuild the original file text: CSVReader splits on commas/newlines, so put them back.
            while ((nextLine = reader.readNext()) != null) {
                for (int i = 0; i < nextLine.length; i++) {
                    if (i == nextLine.length - 1) text.append(nextLine[i]).append("\n");
                    else text.append(nextLine[i]).append(",");
                }
            }
            fileText = text.toString();
            // NOTE: logs the full diary contents to logcat; remove or guard for release builds.
            Log.d(TAG,"fileText - " + fileText);
            String[] tokens = fileText.split("==>>");

            // Seven tokens per DiaryEntry, in the same order exportCSV() writes them.
            int i = 0;
            while (i < tokens.length - 1) {
                DiaryEntry entry = new DiaryEntry();
                entry.setDay(Integer.parseInt(tokens[i++]));
                entry.setMonth(Integer.parseInt(tokens[i++]));
                entry.setYear(Integer.parseInt(tokens[i++]));
                entry.setId(UUID.fromString(tokens[i++]));
                entry.setGroup(UUID.fromString(tokens[i++]));
                entry.setDesc(tokens[i++]);
                entry.setText(tokens[i++]);
                mAppViewModel.insert(entry);
            }
            Toast.makeText(getContext(), "Data imported", Toast.LENGTH_SHORT).show();
        }
        catch (Exception e) {
            Toast.makeText(getContext(), e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Writes every row (month folders and day entries) to
     * {@code <external storage root>/DigitalDiary/diary.csv}, creating the folder if needed and
     * overwriting any existing file.
     *
     * <p><b>File format</b> (despite the .csv name it is not real CSV): every field of every row
     * is written followed by the delimiter {@code ==>>}, with no record separator and no
     * escaping, in this order:
     * <pre>
     *   day==>>month==>>year==>>id==>>group==>>desc==>>text==>>  (repeated per row)
     * </pre>
     * {@code month} is 0-based; {@code id}/{@code group} are UUID strings; {@code desc} and
     * {@code text} are written raw (they may contain commas and newlines). Month folders are rows
     * whose group is {@link MainActivity#grp}. {@link #importCSV()} relies on this exact order.
     *
     * <p>Threading: obtains all rows through a one-shot LiveData observer (removed after the
     * first emission), then writes the file in that callback, i.e. on the main thread.
     */
    // TODO: file I/O runs on the main thread; FileWriter is not closed if an exception occurs
    //  (use try-with-resources); text containing "==>>" will corrupt the backup.
    // NOTE: Environment.getExternalStorageDirectory() is deprecated. On Android 10 (API 29)
    //  scoped storage applies and the manifest does not set requestLegacyExternalStorage, so
    //  writing to the storage root can fail even with WRITE_EXTERNAL_STORAGE granted. The
    //  Storage Access Framework (ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT) would avoid
    //  both this and the MANAGE_EXTERNAL_STORAGE permission (restricted on Google Play).
    private void exportCSV() {
        File folder = new File(Environment.getExternalStorageDirectory() + "/DigitalDiary");
        Log.d(TAG, "CSV filepath : " + folder.getAbsolutePath());
        boolean isFolderCreated = false;
        if(!folder.exists()) {
            isFolderCreated = folder.mkdirs();
            if(!isFolderCreated) {
                Toast.makeText(getContext(), "Unable to create storage folder", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        String filePath = folder.toString() + File.separator +  "diary.csv";

        // One-shot read: Room delivers the current table once, the observer writes the file and
        // then unregisters itself so later DB changes don't re-trigger an export.
        LiveData<List<DiaryEntry>> data = mAppViewModel.getAllEntries();
        data.observe(requireActivity(), new Observer<List<DiaryEntry>>() {
            @Override
            public void onChanged(List<DiaryEntry> journalEntries) {
                try {
                    File csv = new File(filePath);
                    csv.createNewFile();
                    FileWriter fw = new FileWriter(filePath);
                    for (DiaryEntry entry: journalEntries) {
                        fw.append(entry.getDay() + "==>>");
                        fw.append(entry.getMonth() + "==>>");
                        fw.append(entry.getYear() + "==>>");
                        fw.append(entry.getUid() + "==>>");
                        fw.append(entry.getGroup() + "==>>");
                        fw.append(entry.getDesc() + "==>>");
                        fw.append(entry.getText() + "==>>");
                    }
                    fw.flush();
                    fw.close();
                    Toast.makeText(getContext(), "Data exported", Toast.LENGTH_SHORT).show();
                }
                catch (Exception e) {
                    Toast.makeText(getContext(), e.getClass() + " - " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
                data.removeObserver(this);
            }
        });
    }

    /**
     * @return whether the app can read/write the shared storage root: on Android 11+ (API 30, R)
     *         this means "All files access" ({@code MANAGE_EXTERNAL_STORAGE}) is granted; on older
     *         versions both legacy READ_ and WRITE_EXTERNAL_STORAGE runtime permissions are granted.
     */
    private boolean checkStoragePermission() {
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.R){
            return Environment.isExternalStorageManager();
        }
        else{
            boolean readCheck = ContextCompat.checkSelfPermission(requireContext(),
                    Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            boolean writeCheck = ContextCompat.checkSelfPermission(requireContext(),
                    Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            return readCheck && writeCheck;
        }
    }

    /**
     * Starts the storage permission flow.
     * <ul>
     *   <li>Android 11+: opens the system "All files access" settings page for this app (falls
     *       back to the generic all-apps page if the per-app intent cannot be built). The result
     *       comes back to {@link #activityResultLauncher}.</li>
     *   <li>Android 10 and below: shows the runtime permission dialog for READ/WRITE.</li>
     * </ul>
     * Either way the user has to repeat the Export/Import action after granting.
     */
    private void requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                // NOTE: the documented per-app action is ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
                //  (takes a "package:" URI). ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION is the
                //  all-apps list and may not accept a data URI, in which case launch() throws
                //  ActivityNotFoundException and the catch block below is what actually runs.
                Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                intent.addCategory("android.intent.category.DEFAULT");
                intent.setData(Uri.parse(String.format("package:%s", requireContext().getApplicationContext().getPackageName())));
                activityResultLauncher.launch(intent);
            }
            catch (Exception e) {
                // Fallback: the generic "All files access" list of all apps (no package URI).
                Intent intent = new Intent();
                intent.setAction(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                activityResultLauncher.launch(intent);
            }
        } else {
            // NOTE: requests on the Activity, and neither it nor this fragment overrides
            //  onRequestPermissionsResult, so the result is ignored (user must retry the action).
            //  STORAGE_REQUEST_CODE is otherwise unused.
            ActivityCompat.requestPermissions(requireActivity(), storagePermissions, STORAGE_REQUEST_CODE);
        }
    }

    /** Navigation callbacks implemented by the host Activity ({@link MainActivity}). */
    interface GroupCallbacks {
        /**
         * Open {@link MonthPicker}.
         * @param id   folder id to edit (ignored when {@code edit} is false)
         * @param edit true to edit an existing folder, false to create a new one
         */
        void onMonthAdded(UUID id, boolean edit);
        /** Open {@link DayFragment} for the folder with this id. */
        void onMonthSelected(UUID id);
    }

    /**
     * One row of the folder list ({@code fragment_entry_month.xml}): the "Month, Year" title,
     * an edit button and a delete button. Tapping the row opens the folder. Non-static inner
     * class so it can use the fragment's ViewModel, callbacks and Context.
     */
    private class EntryViewHolder extends RecyclerView.ViewHolder {
        /** Folder currently bound to this holder (updated on every {@link #bind}). */
        private DiaryEntry mEntry;
        private final TextView mTxtTitle;

        /** Click listeners are set once here and read {@link #mEntry} lazily at click time. */
        public EntryViewHolder(@NonNull View itemView) {
            super(itemView);
            mTxtTitle = itemView.findViewById(R.id.txt_item_title_group);
            itemView.setOnClickListener(this::launchJournalEntryFragment);

            // Edit: open MonthPicker in edit mode for this folder (bypasses GroupCallbacks).
            itemView.findViewById(R.id.edit_group).setOnClickListener( v ->{
                NavDirections action = MonthFragmentDirections.monthAddedAction(mEntry.getUid(),true);
                MainActivity.navController.navigate(action);
            });

            // Delete: confirm, then remove the folder and all its day entries.
            itemView.findViewById(R.id.delete_group).setOnClickListener( v ->{
                AlertDialog.Builder alert = new AlertDialog.Builder(getContext());
                alert.setTitle("Delete Folder");
                alert.setMessage("Are you sure you want to delete " + MainActivity.getMonthYear(mEntry.getMonth(),mEntry.getYear()) + "?");
                alert.setPositiveButton(android.R.string.yes, (dialog, which) -> {
                    mAppViewModel.deleteGroup(mEntry.getUid());
                    // NOTE: shows the raw UUID to the user; the "Month, Year" label would be friendlier.
                    Toast.makeText(getContext(), mEntry.getUid() + " deleted", Toast.LENGTH_SHORT).show();
                });
                alert.setNegativeButton(android.R.string.no, (dialog, which) -> dialog.dismiss());
                alert.show();
            });
        }

        /** Opens the folder (named after the original journal template's entry screen). */
        private void launchJournalEntryFragment(View v) {
            mCallbacks.onMonthSelected(mEntry.getUid());
        }

        void bind(DiaryEntry entry) {
            mEntry = entry;
            this.mTxtTitle.setText(MainActivity.getMonthYear(mEntry.getMonth(),mEntry.getYear()));
        }
    }

    /** RecyclerView adapter over the month folders; fed by the LiveData observer in {@link #onCreateView}. */
    private class EntryListAdapter extends RecyclerView.Adapter<EntryViewHolder> {
        private final LayoutInflater mInflater;
        private List<DiaryEntry> mGroups;

        public EntryListAdapter(Context context) {
            mInflater = LayoutInflater.from(context);
        }

        @NonNull
        @Override
        public EntryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View itemView = mInflater.inflate(R.layout.fragment_entry_month, parent, false);
            return new EntryViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull EntryViewHolder holder, int position) {
            if (mGroups != null) {
                DiaryEntry current = mGroups.get(position);
                holder.bind(current);
            }
        }

        @Override
        public int getItemCount() {
            return (mGroups == null) ? 0 : mGroups.size();
        }

        /**
         * Replaces the data with {@code entries}, sorted in place oldest-first, and redraws the
         * whole list (no DiffUtil, hence the lint suppression).
         */
        @SuppressLint("NotifyDataSetChanged")
        public void setEntries(List<DiaryEntry> entries) {
            mGroups = entries;
            Collections.sort(mGroups,new entryCompare());
            notifyDataSetChanged();
        }
    }
}
