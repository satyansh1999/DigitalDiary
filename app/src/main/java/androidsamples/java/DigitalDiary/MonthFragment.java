package androidsamples.java.DigitalDiary;

import android.Manifest;
import android.annotation.SuppressLint;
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
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavDirections;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
 * <p><b>Backup file:</b> {@code <external storage root>/DigitalDiary/diary.csv}, UTF-8. The
 * format (CSV with a header row; legacy {@code ==>>} files are still readable) is defined and
 * documented in {@link DiaryBackup}. Access needs "All files access"
 * ({@code MANAGE_EXTERNAL_STORAGE}) on Android 11+ or READ/WRITE_EXTERNAL_STORAGE below that.
 */
public class MonthFragment extends Fragment{
    private static final String TAG = "MonthFragment";
    private AppViewModel mAppViewModel;
    /** The host Activity, set in {@link #onAttach} and cleared in {@link #onDetach}. */
    private GroupCallbacks mCallbacks = null;
    /** Backup folder name, relative to the external storage root. */
    private static final String BACKUP_FOLDER = "DigitalDiary";
    /** Backup file name inside {@link #BACKUP_FOLDER}. */
    private static final String BACKUP_FILE = "diary.csv";
    /** Launches the system "All files access" settings screen (Android 11+). */
    private ActivityResultLauncher<Intent> activityResultLauncher;
    /** Shows the legacy runtime READ/WRITE storage permission dialog (Android 10 and below). */
    private ActivityResultLauncher<String[]> legacyPermissionLauncher;
    private String[] storagePermissions;

    /**
     * Enables the options menu, creates the fragment-scoped ViewModel, and registers the
     * Activity-result launchers used for the storage permission flow. (Launchers must be
     * registered before the fragment is STARTED, hence here rather than on click.)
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
        // shows a toast; the user has to tap Export/Import again afterwards. That screen usually
        // returns RESULT_CANCELED even when access was granted, so the result code is ignored
        // and the permission itself is checked instead.
        activityResultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                new ActivityResultCallback<ActivityResult>() {
                    @Override
                    public void onActivityResult(ActivityResult result) {
                        showPermissionResult(checkStoragePermission());
                    }
                });
        // Android 10 and below: result of the runtime READ/WRITE permission dialog.
        legacyPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                (Map<String, Boolean> grants) -> showPermissionResult(checkStoragePermission()));
    }

    /** Tells the user whether storage access is now granted (they must repeat the action). */
    private void showPermissionResult(boolean granted) {
        if (getContext() == null) return;
        if (granted) {
            Toast.makeText(getContext(), "Permission granted. Tap Export/Import again.", Toast.LENGTH_SHORT).show();
        }
        else {
            Toast.makeText(getContext(), "Storage permission is required to export or import data.", Toast.LENGTH_LONG).show();
        }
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

        // Tied to the view's lifecycle, so the observer is removed when this view is destroyed
        // (e.g. on navigating to DayFragment) instead of piling up on the Activity.
        mAppViewModel.getAllGroups().observe(getViewLifecycleOwner(), adapter::setEntries);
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
            alert.setMessage("Are you sure you want to export data? The data will be saved in the diary.csv file in the DigitalDiary folder of your shared storage, replacing any existing file.");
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
            alert.setTitle("Import data");
            alert.setMessage("Are you sure you want to import data from the diary.csv file in the DigitalDiary folder of your shared storage? You will not lose your current data: entries that already exist are kept and only missing ones are added.");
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

    /** @return the backup file, {@code <external storage root>/DigitalDiary/diary.csv}. */
    // NOTE: Environment.getExternalStorageDirectory() is deprecated. On Android 10 (API 29)
    //  scoped storage applies and the manifest does not set requestLegacyExternalStorage, so
    //  writing to the storage root can fail even with WRITE_EXTERNAL_STORAGE granted. The
    //  Storage Access Framework (ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT) would avoid
    //  both this and the MANAGE_EXTERNAL_STORAGE permission (restricted on Google Play).
    private static File backupFile() {
        return new File(new File(Environment.getExternalStorageDirectory(), BACKUP_FOLDER), BACKUP_FILE);
    }

    /**
     * Restores the backup file into the database, keeping existing data: rows whose id already
     * exists are skipped, missing rows are added with their original ids and group links, so
     * folders and their entries stay connected. Accepts the current CSV format and the legacy
     * {@code ==>>} format (see {@link DiaryBackup}).
     *
     * <p>All-or-nothing: the whole file is parsed and validated before anything is inserted, so
     * a malformed file imports nothing. Reading, parsing and the insert transaction run on the
     * repository's background executor; the outcome (added/skipped counts or an error) is shown
     * as a toast on the main thread.
     */
    private void importCSV() {
        // Application context: the toast still works if the user leaves this screen meanwhile.
        Context appContext = requireContext().getApplicationContext();
        File file = backupFile();
        mAppViewModel.importEntries(
                () -> {
                    if (!file.exists()) {
                        throw new FileNotFoundException(file.getPath());
                    }
                    try (Reader reader = new BufferedReader(new InputStreamReader(
                            new FileInputStream(file), StandardCharsets.UTF_8))) {
                        return DiaryBackup.read(reader);
                    }
                },
                new DiaryRepository.ResultCallback<DiaryRepository.ImportResult>() {
                    @Override
                    public void onSuccess(DiaryRepository.ImportResult result) {
                        String msg = "Data imported: " + result.added + " added";
                        if (result.skipped > 0) msg += ", " + result.skipped + " already present";
                        Toast.makeText(appContext, msg, Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(Exception e) {
                        String msg;
                        if (e instanceof FileNotFoundException) {
                            msg = "Backup file not found. Place your file at " + BACKUP_FOLDER + "/" + BACKUP_FILE + " in shared storage.";
                        }
                        else if (e instanceof DiaryBackup.BackupFormatException) {
                            msg = "Import failed, nothing was imported. The backup file is not valid: " + e.getMessage();
                        }
                        else {
                            Log.e(TAG, "Import failed", e);
                            msg = "Import failed, nothing was imported: " + e.getMessage();
                        }
                        Toast.makeText(appContext, msg, Toast.LENGTH_LONG).show();
                    }
                });
    }

    /**
     * Writes every row (month folders and day entries) to the backup file in the CSV format
     * defined by {@link DiaryBackup}, creating the folder if needed and overwriting any existing
     * file. The rows are read once (not observed), and reading plus file I/O run on the
     * repository's background executor; the result is shown as a toast on the main thread.
     */
    private void exportCSV() {
        // Application context: the toast still works if the user leaves this screen meanwhile.
        Context appContext = requireContext().getApplicationContext();
        File file = backupFile();
        mAppViewModel.exportEntries(
                entries -> {
                    File folder = file.getParentFile();
                    if (folder != null && !folder.exists() && !folder.mkdirs()) {
                        throw new IOException("Unable to create the " + BACKUP_FOLDER + " folder");
                    }
                    // Write to a temporary file and then swap it in, so a failed export never
                    // leaves a truncated diary.csv in place of the previous good backup.
                    File tmp = new File(file.getPath() + ".tmp");
                    try (Writer writer = new BufferedWriter(new OutputStreamWriter(
                            new FileOutputStream(tmp), StandardCharsets.UTF_8))) {
                        DiaryBackup.write(entries, writer);
                    }
                    catch (IOException | RuntimeException e) {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                        throw e;
                    }
                    if (!tmp.renameTo(file)) {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                        throw new IOException("Unable to replace " + file.getName());
                    }
                },
                new DiaryRepository.ResultCallback<Integer>() {
                    @Override
                    public void onSuccess(Integer count) {
                        Toast.makeText(appContext, "Data exported to " + BACKUP_FOLDER + "/" + BACKUP_FILE, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(Exception e) {
                        Log.e(TAG, "Export failed", e);
                        Toast.makeText(appContext, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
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
     *       back to the all-apps list if the per-app page cannot be opened). The result comes
     *       back to {@link #activityResultLauncher}. {@link AppLock#skipNextLock()} is called
     *       first so returning from Settings does not show the lock screen.</li>
     *   <li>Android 10 and below: shows the runtime permission dialog for READ/WRITE; the result
     *       comes back to {@link #legacyPermissionLauncher}.</li>
     * </ul>
     * Either way the user is told the outcome and has to repeat the Export/Import action.
     */
    private void requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            AppLock.skipNextLock();
            try {
                // Per-app page (needs a "package:" URI).
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + requireContext().getPackageName()));
                activityResultLauncher.launch(intent);
            }
            catch (Exception e) {
                try {
                    // Fallback: the generic "All files access" list of all apps (no package URI).
                    activityResultLauncher.launch(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                }
                catch (Exception e2) {
                    Log.e(TAG, "Cannot open the All files access settings", e2);
                    // Settings never opened, so withdraw the skip; otherwise the next normal trip
                    // to the background would not lock the app.
                    AppLock.cancelSkipNextLock();
                    Toast.makeText(getContext(), "Please allow \"All files access\" for this app in system Settings.", Toast.LENGTH_LONG).show();
                }
            }
        } else {
            legacyPermissionLauncher.launch(storagePermissions);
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
