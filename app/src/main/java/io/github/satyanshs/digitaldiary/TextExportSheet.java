package io.github.satyanshs.digitaldiary;

import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.TextAppearanceSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.os.BundleCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import java.util.Locale;

/**
 * "Save as PDF or text" ({@link TextExport}): the dates with shortcuts ({@link ExportPeriod}), the
 * number of entries, the format and a warning, then the system's "save file" picker, then the
 * progress. {@link TextExportViewModel} does the work.
 *
 * <p>The sheet stays open behind the picker and remembers the chosen file until it is written, so
 * a rotation or the end of the process in between loses nothing. If the app was locked meanwhile,
 * the file is written only after the PIN: it can be read by anyone, unlike a backup.
 */
public class TextExportSheet extends SecureBottomSheet {
  private static final String ARG_FILTER = "filter";
  private static final String ARG_QUERY = "query";
  private static final String ARG_FOLDER_MONTH = "folderMonth";
  private static final String STATE_FILTER = "filter";
  private static final String TAG_FROM = "from";
  private static final String TAG_TO = "to";
  /** The years that the date picker's calendar has. */
  private static final int PICKER_FIRST_YEAR = 1900, PICKER_LAST_YEAR = 2100;
  private static final int[] SHORTCUTS = {R.id.export_this_month, R.id.export_last_3_months,
      R.id.export_this_year, R.id.export_all}; // as ExportPeriod.Shortcut
  private static final String STATE_FILE = "file";
  private static final String STATE_FILE_IS_PDF = "fileIsPdf";

  private TextExportViewModel mModel;
  /** The file to write, as soon as the entries are there and the app is unlocked. */
  @Nullable private Uri mFile;
  private boolean mFileIsPdf;
  /** What to save, with the dates chosen in the sheet. */
  private SearchFilter mFilter;
  @Nullable private String mQuery;
  /** The dates shown; null while they are not known. */
  @Nullable private ExportPeriod.Range mRange;

  private TextView mStatus;
  private MaterialButton mFrom;
  private MaterialButton mTo;
  private ChipGroup mShortcuts;
  private MaterialSwitch mCover;
  private RadioGroup mFormat;
  private LinearProgressIndicator mProgress;
  private View mCancel;
  private View mSave;

  private final ActivityResultLauncher<String> mCreatePdf = registerForActivityResult(
      new ActivityResultContracts.CreateDocument("application/pdf"),
      file -> onFileChosen(file, true));
  private final ActivityResultLauncher<String> mCreateText = registerForActivityResult(
      new ActivityResultContracts.CreateDocument("text/plain"),
      file -> onFileChosen(file, false));

  /** @param folderMonth a day of the month of {@code filter.folder}, or 0 without one */
  @NonNull
  static TextExportSheet create(@NonNull SearchFilter filter, @Nullable String query,
                                int folderMonth) {
    Bundle args = new Bundle(3);
    args.putString(ARG_FILTER, filter.encode());
    args.putString(ARG_QUERY, query);
    args.putInt(ARG_FOLDER_MONTH, folderMonth);
    TextExportSheet sheet = new TextExportSheet();
    sheet.setArguments(args);
    return sheet;
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    Bundle args = requireArguments();
    mQuery = args.getString(ARG_QUERY);
    mFilter = SearchFilter.decode((savedInstanceState != null ? savedInstanceState : args)
        .getString(savedInstanceState != null ? STATE_FILTER : ARG_FILTER));
    if (savedInstanceState != null) {
      mFile = BundleCompat.getParcelable(savedInstanceState, STATE_FILE, Uri.class);
      mFileIsPdf = savedInstanceState.getBoolean(STATE_FILE_IS_PDF);
    }
    mModel = new ViewModelProvider(this).get(TextExportViewModel.class);
    mModel.load(mFilter, mQuery);
    // MaterialDatePicker is final, so its window is made secure from outside, before it is shown
    // (also when it comes back after a rotation).
    getChildFragmentManager().registerFragmentLifecycleCallbacks(
        new FragmentManager.FragmentLifecycleCallbacks() {
          @Override
          public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                            @NonNull View v, @Nullable Bundle state) {
            if (f instanceof DialogFragment) SecureWindows.apply(((DialogFragment) f).getDialog());
          }
        }, false);
    for (String tag : new String[]{TAG_FROM, TAG_TO}) {
      Fragment picker = getChildFragmentManager().findFragmentByTag(tag);
      if (picker instanceof MaterialDatePicker) listenTo((MaterialDatePicker<?>) picker, tag);
    }
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_text_export, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    boolean search = ExportPeriod.isSearch(mFilter, mQuery);
    TextView found = view.findViewById(R.id.export_search);
    found.setVisibility(search ? View.VISIBLE : View.GONE);
    if (search) found.setText(getString(R.string.export_search, searchName()));
    mStatus = view.findViewById(R.id.export_status);
    mFrom = view.findViewById(R.id.export_from);
    mTo = view.findViewById(R.id.export_to);
    // In code: the button stays on one line whatever its style says, and would cut the date.
    mFrom.setSingleLine(false);
    mTo.setSingleLine(false);
    mFrom.setOnClickListener(v -> pickDate(TAG_FROM));
    mTo.setOnClickListener(v -> pickDate(TAG_TO));
    mShortcuts = view.findViewById(R.id.export_shortcuts);
    for (ExportPeriod.Shortcut shortcut : ExportPeriod.Shortcut.values()) {
      mShortcuts.findViewById(SHORTCUTS[shortcut.ordinal()]).setOnClickListener(
          v -> setFilter(ExportPeriod.choose(shortcut, mFilter, Days.today())));
    }
    if (search) ((Chip) view.findViewById(R.id.export_all)).setText(R.string.export_all_dates);
    mCover = view.findViewById(R.id.export_cover);
    mFormat = view.findViewById(R.id.export_format);
    mProgress = view.findViewById(R.id.export_progress);
    mCancel = view.findViewById(R.id.export_cancel);
    mSave = view.findViewById(R.id.export_save);
    TextView pdf = view.findViewById(R.id.export_format_pdf);
    pdf.setText(withHint(R.string.export_pdf, R.string.export_pdf_hint));
    TextView text = view.findViewById(R.id.export_format_text);
    text.setText(withHint(R.string.export_text, R.string.export_text_hint));
    mFormat.setOnCheckedChangeListener((group, id) -> enableCover());
    mCancel.setOnClickListener(v -> dismiss());
    mSave.setOnClickListener(v -> chooseFile());
    mModel.getState().observe(getViewLifecycleOwner(), this::show);
  }

  @Override
  public void onResume() {
    super.onResume();
    writeIfPossible(); // perhaps the app has just been unlocked
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putString(STATE_FILTER, mFilter.encode());
    outState.putParcelable(STATE_FILE, mFile);
    outState.putBoolean(STATE_FILE_IS_PDF, mFileIsPdf);
  }

  private int folderMonth() {
    return requireArguments().getInt(ARG_FOLDER_MONTH);
  }

  @NonNull
  private String searchName() {
    return ExportPeriod.searchName(mFilter, mQuery, SearchChips.of(getResources()),
        Locale.getDefault());
  }

  // --- Dates ---------------------------------------------------------------------------------------

  private void setFilter(@NonNull SearchFilter filter) {
    if (mFilter.equals(filter)) {
      showDates(); // a tap on a chip unchecks it
      return;
    }
    mFilter = filter;
    mModel.select(filter);
  }

  private void showDates() {
    mFrom.setText(withDate(R.string.export_from, mRange == null ? null : mRange.from));
    mTo.setText(withDate(R.string.export_to, mRange == null ? null : mRange.to));
    int today = Days.today();
    for (ExportPeriod.Shortcut shortcut : ExportPeriod.Shortcut.values()) {
      ((Chip) mShortcuts.findViewById(SHORTCUTS[shortcut.ordinal()]))
          .setChecked(ExportPeriod.isChosen(shortcut, mFilter, today));
    }
  }

  /** "From" in small letters with the date below. */
  @NonNull
  private CharSequence withDate(@StringRes int label, @Nullable Integer date) {
    SpannableStringBuilder out = new SpannableStringBuilder(getString(label));
    out.setSpan(new TextAppearanceSpan(requireContext(),
        com.google.android.material.R.style.TextAppearance_Material3_BodySmall),
        0, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    return out.append('\n').append(date == null ? "–" : DateLabels.shortDate(Days.year(date),
        Days.month(date), Days.day(date), Locale.getDefault()));
  }

  private void pickDate(@NonNull String tag) {
    FragmentManager fm = getChildFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG_FROM) != null
        || fm.findFragmentByTag(TAG_TO) != null) {
      return;
    }
    boolean from = tag.equals(TAG_FROM);
    int date = mRange == null ? Days.today() : from ? mRange.from : mRange.to;
    MaterialDatePicker.Builder<Long> builder = MaterialDatePicker.Builder.datePicker()
        .setTitleText(from ? R.string.export_from : R.string.export_to);
    if (Days.year(date) >= PICKER_FIRST_YEAR && Days.year(date) <= PICKER_LAST_YEAR) {
      builder.setSelection(DateLabels.toUtcMillis(Days.year(date), Days.month(date), Days.day(date)));
    }
    MaterialDatePicker<Long> picker = builder.build();
    listenTo(picker, tag);
    picker.show(fm, tag);
  }

  private void listenTo(@NonNull MaterialDatePicker<?> picker, @NonNull String tag) {
    picker.addOnPositiveButtonClickListener(selection -> {
      if (!(selection instanceof Long)) return;
      int[] parts = DateLabels.fromUtcMillis((Long) selection);
      int date = Days.number(parts[0], parts[1], parts[2]);
      // The other date follows if it would be on the wrong side.
      setFilter(tag.equals(TAG_FROM)
          ? ExportPeriod.own(mFilter, date, mRange == null ? date : Math.max(date, mRange.to))
          : ExportPeriod.own(mFilter, mRange == null ? date : Math.min(date, mRange.from), date));
    });
  }

  // --- Saving --------------------------------------------------------------------------------------

  private void enableCover() {
    mCover.setEnabled(mFormat.isEnabled()
        && mFormat.getCheckedRadioButtonId() == R.id.export_format_pdf);
  }

  /** The label with a smaller second line. */
  @NonNull
  private CharSequence withHint(@StringRes int label, @StringRes int hint) {
    SpannableStringBuilder out = new SpannableStringBuilder(getString(label)).append('\n');
    int start = out.length();
    out.append(getString(hint));
    out.setSpan(new TextAppearanceSpan(requireContext(),
        com.google.android.material.R.style.TextAppearance_Material3_BodySmall),
        start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    return out;
  }

  private void chooseFile() {
    if (!mModel.isReady() || mFile != null) return;
    boolean pdf = mFormat.getCheckedRadioButtonId() == R.id.export_format_pdf;
    String name = ExportPeriod.name(mFilter, mQuery, folderMonth(),
        SearchChips.of(getResources()), Locale.getDefault()).replace('–', '-');
    String file = ExportText.fileName(getString(R.string.export_file_name, name),
        getString(R.string.app_name)) + (pdf ? ".pdf" : ".txt");
    if (!AppLock.launchExternal(() -> (pdf ? mCreatePdf : mCreateText).launch(file))) {
      mStatus.setText(R.string.backup_error_no_picker);
    }
  }

  private void onFileChosen(@Nullable Uri file, boolean pdf) {
    AppLock.cancelSkipNextLock();
    if (file == null) return; // cancelled: nothing was created
    mFile = file;
    mFileIsPdf = pdf;
    writeIfPossible();
  }

  private void writeIfPossible() {
    if (mFile == null || mRange == null || !mModel.isReady() || AppLock.isLocked()) return;
    mModel.write(mFile, new TextExportViewModel.Style(mFileIsPdf, mCover.isChecked(),
        ExportPeriod.isSearch(mFilter, mQuery) ? searchName() : getString(R.string.export_cover_title),
        ExportPeriod.heading(mFilter, mQuery, folderMonth(), mRange,
            SearchChips.of(getResources()), Locale.getDefault()), mRange));
  }

  private void show(@NonNull TextExportViewModel.State state) {
    boolean writing = state.step == TextExportViewModel.Step.WRITING;
    setCancelable(!writing);
    mCancel.setEnabled(!writing);
    mSave.setEnabled(mModel.isReady() && mFile == null);
    mFormat.setEnabled(!writing);
    for (int i = 0; i < mFormat.getChildCount(); i++) mFormat.getChildAt(i).setEnabled(!writing);
    for (int i = 0; i < mShortcuts.getChildCount(); i++) {
      mShortcuts.getChildAt(i).setEnabled(!writing);
    }
    mFrom.setEnabled(!writing);
    mTo.setEnabled(!writing);
    enableCover();
    if (state.step != TextExportViewModel.Step.LOADING) {
      mRange = ExportPeriod.range(mFilter, folderMonth(), state.rows);
    }
    showDates();
    int count = state.rows.size();
    mProgress.setVisibility(writing ? View.VISIBLE : View.INVISIBLE);
    switch (state.step) {
      case LOADING:
        mStatus.setText(R.string.export_counting);
        break;
      case LOAD_FAILED:
        mStatus.setText(R.string.export_load_failed);
        break;
      case READY:
        mStatus.setText(count == 0 ? getString(R.string.entry_count_none) : getResources()
            .getQuantityString(R.plurals.entry_count, count, count));
        writeIfPossible();
        break;
      case WRITING:
        mProgress.setMax(count);
        mProgress.setProgressCompat(state.written, true);
        mStatus.setText(state.written < count
            ? getString(R.string.export_progress, state.written + 1, count)
            : getString(R.string.export_finishing));
        break;
      default:
        mFile = null;
        boolean saved = state.step == TextExportViewModel.Step.SAVED;
        FragmentActivity activity = requireActivity();
        dismissAllowingStateLoss();
        say(activity, saved ? getResources().getQuantityString(
            R.plurals.export_done, count, count) : getString(R.string.export_failed));
        break;
    }
  }

  /** A Snackbar on the screen below, which may be another one than where this began. */
  private static void say(@NonNull FragmentActivity activity, @NonNull String message) {
    Fragment host = activity.getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
    Fragment screen = host == null ? null
        : host.getChildFragmentManager().getPrimaryNavigationFragment();
    View view = screen == null ? null : screen.getView();
    if (view == null) {
      Toast.makeText(activity.getApplicationContext(), message, Toast.LENGTH_LONG).show();
    } else {
      NavHelper.snackbar(screen, view, message, Snackbar.LENGTH_LONG).show();
    }
  }
}
