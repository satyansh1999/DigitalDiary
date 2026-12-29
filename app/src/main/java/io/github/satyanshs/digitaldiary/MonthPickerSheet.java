package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Bottom sheet that creates a month or changes the month/year of an existing one
 * ({@code sheet_month_picker.xml}; nav_graph {@code <dialog>} destination
 * {@code monthPickerSheet}).
 *
 * <p>Safe Args: {@code folderId} = the month to change, or {@code null} to create one. Opened by
 * {@link MonthFragment} ("New month" in the latest year's heading, row menu "Change month") and {@link DayFragment}
 * (toolbar "Change month").
 *
 * <p>The user picks a year (‹ › buttons or typing, 1-9999) and one of twelve month buttons
 * (localised short names). The current month (create) or the folder's month (change) is
 * preselected. A month/year that already exists shows an inline message:
 * <ul>
 *   <li>create mode: "March 2026 already exists" and the confirm button turns into "Open",
 *       which opens the existing month;</li>
 *   <li>change mode: the same message in the error colour, and the confirm button is
 *       disabled.</li>
 * </ul>
 * "Create" inserts the folder and opens it ({@code openMonthAction}, which also closes the
 * sheet); "Save" updates the folder (its entries keep their own dates) and closes the sheet.
 *
 * <p>Create and Save are disabled from the first tap until the write has finished, so a double
 * tap can't create two folders (B8); if the write fails they are enabled again and an error is
 * shown.
 *
 * <p>The selection survives rotation (instance state). The sheet window is marked secure in
 * {@link #onCreateDialog}, before it is first shown.
 */
public class MonthPickerSheet extends BottomSheetDialogFragment {
  private static final String STATE_YEAR = "year", STATE_MONTH = "month", STATE_FILLED = "filled";
  private static final int MIN_YEAR = 1, MAX_YEAR = 9999;

  private AppViewModel mViewModel;
  /** Month being changed; null in create mode. */
  @Nullable
  private UUID mFolderId;
  /** The folder being changed (change mode); null until loaded. */
  @Nullable
  private DiaryEntry mFolder;
  /** All existing months, for the "already exists" check. */
  private List<DiaryEntry> mAllFolders = Collections.emptyList();
  /** Selected 0-based month. */
  private int mMonth;
  /** Selected year, or 0 while the year field holds no valid year. */
  private int mYear;
  /** Change mode: true once the selection was initialised from the folder (or restored). */
  private boolean mFilled;
  /** Create mode, duplicate selected: the existing month to open instead. */
  @Nullable
  private DiaryEntry mExisting;

  private EditText mYearField;
  private final MaterialButton[] mMonthButtons = new MaterialButton[12];
  private TextView mError;
  private MaterialButton mConfirm;
  /** True while Create/Save is being written; keeps the confirm button disabled. */
  private boolean mSaving;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mFolderId = MonthPickerSheetArgs.fromBundle(requireArguments()).getFolderId();
    if (savedInstanceState != null) {
      mYear = savedInstanceState.getInt(STATE_YEAR);
      mMonth = savedInstanceState.getInt(STATE_MONTH);
      mFilled = savedInstanceState.getBoolean(STATE_FILLED);
    } else {
      Calendar today = Calendar.getInstance();
      mYear = today.get(Calendar.YEAR);
      mMonth = today.get(Calendar.MONTH);
    }
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_month_picker, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    boolean create = mFolderId == null;
    TextView title = view.findViewById(R.id.text_sheet_title);
    title.setText(create ? R.string.sheet_new_month_title : R.string.sheet_change_month_title);
    view.findViewById(R.id.text_sheet_helper).setVisibility(create ? View.GONE : View.VISIBLE);

    mYearField = view.findViewById(R.id.edit_year);
    mError = view.findViewById(R.id.text_month_error);
    mConfirm = view.findViewById(R.id.button_sheet_confirm);
    view.findViewById(R.id.button_sheet_cancel).setOnClickListener(v -> dismiss());
    mConfirm.setOnClickListener(v -> confirm());

    view.findViewById(R.id.button_year_previous).setOnClickListener(v -> stepYear(-1));
    view.findViewById(R.id.button_year_next).setOnClickListener(v -> stepYear(+1));
    if (savedInstanceState == null) showYear();
    mYearField.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

      @Override
      public void afterTextChanged(Editable s) {
        mYear = parseYear(s.toString());
        validate();
      }
    });
    mYearField.setOnEditorActionListener((v, actionId, event) -> {
      if (actionId == EditorInfo.IME_ACTION_DONE) mYearField.clearFocus();
      return false;
    });

    addMonthButtons(view.findViewById(R.id.grid_months));
    checkMonthButton();

    mViewModel.getAllFolders().observe(getViewLifecycleOwner(), folders -> {
      mAllFolders = folders;
      validate();
    });
    if (!create) {
      mViewModel.getEntry(mFolderId).observe(getViewLifecycleOwner(), folder -> {
        mFolder = folder;
        if (folder != null && !mFilled) {
          mFilled = true;
          mYear = folder.getYear();
          mMonth = folder.getMonth();
          showYear();
          checkMonthButton();
        }
        validate();
      });
    }
    validate();
  }

  /**
   * Marks the sheet's window secure before it is first shown (dialog windows do not inherit
   * FLAG_SECURE from the Activity; see {@link SecureWindows}).
   */
  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    Dialog dialog = super.onCreateDialog(savedInstanceState);
    SecureWindows.apply(dialog);
    return dialog;
  }

  /** Expands the sheet fully (also in landscape). */
  @Override
  public void onStart() {
    super.onStart();
    Dialog dialog = getDialog();
    if (dialog instanceof BottomSheetDialog) {
      BottomSheetBehavior<?> behavior = ((BottomSheetDialog) dialog).getBehavior();
      behavior.setSkipCollapsed(true);
      behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putInt(STATE_YEAR, mYear);
    outState.putInt(STATE_MONTH, mMonth);
    outState.putBoolean(STATE_FILLED, mFilled);
  }

  /** Adds the twelve checkable month buttons, four per row. */
  private void addMonthButtons(@NonNull GridLayout grid) {
    LayoutInflater inflater = LayoutInflater.from(grid.getContext());
    Locale locale = Locale.getDefault();
    for (int month = 0; month < 12; month++) {
      MaterialButton button = (MaterialButton) inflater.inflate(R.layout.item_month_button, grid, false);
      button.setText(DateLabels.shortMonth(month, locale));
      button.setContentDescription(DateLabels.monthName(month, locale));
      GridLayout.LayoutParams params = new GridLayout.LayoutParams(
          GridLayout.spec(month / 4), GridLayout.spec(month % 4, 1f));
      params.width = 0;
      int margin = getResources().getDimensionPixelSize(R.dimen.list_spacing) / 2;
      params.setMargins(margin, margin, margin, margin);
      final int selected = month;
      button.setOnClickListener(v -> {
        mMonth = selected;
        checkMonthButton();
        validate();
      });
      grid.addView(button, params);
      mMonthButtons[month] = button;
    }
  }

  /** Checks the button of {@link #mMonth} and unchecks the others (single choice). */
  private void checkMonthButton() {
    for (int i = 0; i < mMonthButtons.length; i++) {
      mMonthButtons[i].setChecked(i == mMonth);
    }
  }

  /** ‹ / › : moves the year by one within 1-9999 (from the current year if the field is invalid). */
  private void stepYear(int delta) {
    int base = mYear != 0 ? mYear : Calendar.getInstance().get(Calendar.YEAR);
    mYear = Math.max(MIN_YEAR, Math.min(MAX_YEAR, base + delta));
    showYear();
    validate();
  }

  /** Writes {@link #mYear} into the year field (the text watcher then re-validates). */
  private void showYear() {
    mYearField.setText(String.valueOf(mYear));
    mYearField.setSelection(mYearField.getText().length());
  }

  /** @return the year typed, or 0 if it is empty, not a number or outside 1-9999. */
  private static int parseYear(@NonNull String text) {
    try {
      int year = Integer.parseInt(text.trim());
      return year >= MIN_YEAR && year <= MAX_YEAR ? year : 0;
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  /**
   * Updates the inline error and the confirm button for the current selection: invalid year,
   * month that already exists (create: offer "Open"; change: disabled), or OK.
   */
  private void validate() {
    if (mConfirm == null || mSaving) return;
    boolean create = mFolderId == null;
    mExisting = null;
    String error = null;
    if (mYear == 0) {
      error = getString(R.string.year_invalid);
    } else {
      for (DiaryEntry folder : mAllFolders) {
        if (folder.getYear() == mYear && folder.getMonth() == mMonth
            && !folder.getId().equals(mFolderId)) {
          mExisting = folder;
          error = getString(R.string.month_exists,
              DateLabels.monthYear(mMonth, mYear, Locale.getDefault()));
          break;
        }
      }
    }
    mError.setText(error);
    // INVISIBLE, not GONE: the sheet keeps its height when the message comes and goes.
    mError.setVisibility(error == null ? View.INVISIBLE : View.VISIBLE);
    // In create mode an existing month is not an error (the button offers to open it).
    boolean info = create && mExisting != null;
    mError.setTextColor(MaterialColors.getColor(mError, info
        ? com.google.android.material.R.attr.colorOnSurfaceVariant
        : androidx.appcompat.R.attr.colorError));

    if (create) {
      mConfirm.setText(mExisting != null ? R.string.action_open : R.string.action_create);
      mConfirm.setEnabled(mYear != 0);
    } else {
      mConfirm.setText(R.string.action_save);
      // Change mode waits for the folder to load, and refuses duplicates.
      mConfirm.setEnabled(error == null && mFolder != null);
    }
  }

  /** Create / Open / Save. */
  private void confirm() {
    if (mYear == 0 || mSaving) return;
    if (mFolderId == null) {
      if (mExisting != null) {
        // Closes this sheet (popUpTo inclusive) and opens the month.
        NavHelper.navigate(this, MonthPickerSheetDirections.openMonthAction(mExisting.getId()));
        return;
      }
      // A new DiaryEntry defaults to the month-folder sentinel group, which makes it a folder.
      DiaryEntry folder = new DiaryEntry();
      folder.setYear(mYear);
      folder.setMonth(mMonth);
      setSaving(true);
      mViewModel.insert(folder, new DiaryRepository.ResultCallback<DiaryEntry>() {
        @Override
        public void onSuccess(DiaryEntry inserted) {
          if (!isAdded()) return;
          NavHelper.navigate(MonthPickerSheet.this,
              MonthPickerSheetDirections.openMonthAction(inserted.getId()));
        }

        @Override
        public void onError(Exception e) {
          saveFailed();
        }
      });
    } else if (mFolder != null) {
      mFolder.setYear(mYear);
      mFolder.setMonth(mMonth);
      setSaving(true);
      mViewModel.update(mFolder, new DiaryRepository.ResultCallback<Boolean>() {
        @Override
        public void onSuccess(Boolean updated) {
          if (isAdded()) dismiss();
        }

        @Override
        public void onError(Exception e) {
          saveFailed();
        }
      });
    }
  }

  /** Disables (or re-enables) the confirm button while a write is in progress. */
  private void setSaving(boolean saving) {
    mSaving = saving;
    if (saving) {
      mConfirm.setEnabled(false);
    } else {
      validate();
    }
  }

  /** The write failed: shows an error and lets the user try again. */
  private void saveFailed() {
    if (!isAdded() || mConfirm == null) return;
    setSaving(false);
    mError.setText(R.string.month_save_failed);
    mError.setTextColor(MaterialColors.getColor(mError, androidx.appcompat.R.attr.colorError));
    mError.setVisibility(View.VISIBLE);
  }
}
