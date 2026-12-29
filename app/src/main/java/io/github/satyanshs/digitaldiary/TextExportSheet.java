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
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

/**
 * "Save as PDF or text" ({@link TextExport}): the number of entries, the format and a warning, then
 * the system's "save file" picker, then the progress. {@link TextExportViewModel} does the work.
 *
 * <p>The sheet stays open behind the picker and remembers the chosen file until it is written, so
 * a rotation or the end of the process in between loses nothing. If the app was locked meanwhile,
 * the file is written only after the PIN: it can be read by anyone, unlike a backup.
 */
public class TextExportSheet extends SecureBottomSheet {
  private static final String ARG_FILTER = "filter";
  private static final String ARG_QUERY = "query";
  private static final String ARG_NAME = "name";
  private static final String STATE_FILE = "file";
  private static final String STATE_FILE_IS_PDF = "fileIsPdf";

  private TextExportViewModel mModel;
  /** The file to write, as soon as the entries are there and the app is unlocked. */
  @Nullable private Uri mFile;
  private boolean mFileIsPdf;

  private TextView mStatus;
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

  @NonNull
  static TextExportSheet create(@NonNull SearchFilter filter, @Nullable String query,
                                @NonNull String name) {
    Bundle args = new Bundle(3);
    args.putString(ARG_FILTER, filter.encode());
    args.putString(ARG_QUERY, query);
    args.putString(ARG_NAME, name);
    TextExportSheet sheet = new TextExportSheet();
    sheet.setArguments(args);
    return sheet;
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    if (savedInstanceState != null) {
      mFile = BundleCompat.getParcelable(savedInstanceState, STATE_FILE, Uri.class);
      mFileIsPdf = savedInstanceState.getBoolean(STATE_FILE_IS_PDF);
    }
    mModel = new ViewModelProvider(this).get(TextExportViewModel.class);
    Bundle args = requireArguments();
    mModel.load(SearchFilter.decode(args.getString(ARG_FILTER)), args.getString(ARG_QUERY));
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
    TextView title = view.findViewById(R.id.export_title);
    title.setText(getString(R.string.export_title, name()));
    mStatus = view.findViewById(R.id.export_status);
    mFormat = view.findViewById(R.id.export_format);
    mProgress = view.findViewById(R.id.export_progress);
    mCancel = view.findViewById(R.id.export_cancel);
    mSave = view.findViewById(R.id.export_save);
    TextView pdf = view.findViewById(R.id.export_format_pdf);
    pdf.setText(withHint(R.string.export_pdf, R.string.export_pdf_hint));
    TextView text = view.findViewById(R.id.export_format_text);
    text.setText(withHint(R.string.export_text, R.string.export_text_hint));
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
    outState.putParcelable(STATE_FILE, mFile);
    outState.putBoolean(STATE_FILE_IS_PDF, mFileIsPdf);
  }

  @NonNull
  private String name() {
    return requireArguments().getString(ARG_NAME, "");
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
    String file = ExportText.fileName(getString(R.string.export_file_name, name()),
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
    if (mFile != null && mModel.isReady() && !AppLock.isLocked()) {
      mModel.write(mFile, name(), mFileIsPdf);
    }
  }

  private void show(@NonNull TextExportViewModel.State state) {
    boolean writing = state.step == TextExportViewModel.Step.WRITING;
    setCancelable(!writing);
    mCancel.setEnabled(!writing);
    mSave.setEnabled(mModel.isReady() && mFile == null);
    for (int i = 0; i < mFormat.getChildCount(); i++) mFormat.getChildAt(i).setEnabled(!writing);
    mProgress.setVisibility(writing ? View.VISIBLE : View.INVISIBLE);
    switch (state.step) {
      case LOADING:
        mStatus.setText(R.string.export_counting);
        break;
      case LOAD_FAILED:
        mStatus.setText(R.string.export_load_failed);
        break;
      case READY:
        mStatus.setText(state.count == 0 ? getString(R.string.entry_count_none) : getResources()
            .getQuantityString(R.plurals.entry_count, state.count, state.count));
        writeIfPossible();
        break;
      case WRITING:
        mProgress.setMax(state.count);
        mProgress.setProgressCompat(state.written, true);
        mStatus.setText(state.written < state.count
            ? getString(R.string.export_progress, state.written + 1, state.count)
            : getString(R.string.export_finishing));
        break;
      default:
        mFile = null;
        boolean saved = state.step == TextExportViewModel.Step.SAVED;
        FragmentActivity activity = requireActivity();
        dismissAllowingStateLoss();
        say(activity, saved ? getResources().getQuantityString(
            R.plurals.export_done, state.count, state.count) : getString(R.string.export_failed));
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
