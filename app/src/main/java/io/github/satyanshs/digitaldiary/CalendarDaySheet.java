package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavDirections;

import com.google.android.material.button.MaterialButton;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Bottom sheet of one calendar day ({@link CalendarFragment}, shown on its child
 * FragmentManager): the entries dated that day (tap to open), or "Nothing written on this day",
 * and a button to write an entry for that day:
 * <ul>
 *   <li>the diary has the day's month: "Write an entry for this day" opens the editor in that
 *       month with the day preset ({@code addEntryAction}, argument {@code day});</li>
 *   <li>it doesn't: "March 2026 isn't in your diary yet." and "Create March 2026 and write",
 *       which inserts the month folder (button disabled while writing, so a double tap can't
 *       create two) and then opens the editor.</li>
 * </ul>
 * Secure, rotation-safe (arguments only; the data is observed again).
 */
public class CalendarDaySheet extends SecureBottomSheet {
  static final String TAG = "calendar_day_sheet";
  private static final String ARG_YEAR = "year", ARG_MONTH = "month", ARG_DAY = "day";

  private AppViewModel mViewModel;
  private int mYear, mMonth, mDay;
  private List<EntryPreview> mEntries = Collections.emptyList();
  @Nullable private List<DiaryEntry> mFolders;
  private boolean mCreating;

  private TextView mCount, mHint;
  private ViewGroup mRows;
  private MaterialButton mWrite;

  @NonNull
  static CalendarDaySheet newInstance(int year, int month, int day) {
    CalendarDaySheet sheet = new CalendarDaySheet();
    Bundle args = new Bundle();
    args.putInt(ARG_YEAR, year);
    args.putInt(ARG_MONTH, month);
    args.putInt(ARG_DAY, day);
    sheet.setArguments(args);
    return sheet;
  }

  /** Shows the sheet unless one is already showing or the state is saved. */
  void showOnce(@NonNull FragmentManager fm) {
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) return;
    show(fm, TAG);
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    Bundle args = requireArguments();
    mYear = args.getInt(ARG_YEAR);
    mMonth = args.getInt(ARG_MONTH);
    mDay = args.getInt(ARG_DAY);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_calendar_day, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    TextView title = view.findViewById(R.id.text_day_sheet_title);
    title.setText(DateLabels.fullDate(mYear, mMonth, mDay, Locale.getDefault()));
    mCount = view.findViewById(R.id.text_day_sheet_count);
    mHint = view.findViewById(R.id.text_day_sheet_hint);
    mRows = view.findViewById(R.id.rows_day_sheet);
    mWrite = view.findViewById(R.id.button_day_sheet_write);
    mWrite.setOnClickListener(v -> write());

    mViewModel.search(null, SearchFilter.NONE.withYear(mYear)).observe(getViewLifecycleOwner(), rows -> {
      mEntries = CalendarFragment.entriesOn(CalendarViewModel.inMonth(rows, mMonth), mDay);
      render();
    });
    mViewModel.getAllFolders().observe(getViewLifecycleOwner(), folders -> {
      mFolders = folders;
      render();
    });
  }

  private void render() {
    int n = mEntries.size();
    mCount.setText(n == 0 ? getString(R.string.calendar_day_none)
        : getResources().getQuantityString(R.plurals.entry_count, n, n));
    mRows.removeAllViews();
    LayoutInflater inflater = LayoutInflater.from(mRows.getContext());
    String untitled = getString(R.string.entry_untitled);
    for (EntryPreview entry : mEntries) {
      View row = inflater.inflate(R.layout.item_calendar_day_entry, mRows, false);
      boolean hasTitle = entry.title != null && !entry.title.trim().isEmpty();
      ((TextView) row.findViewById(R.id.text_day_entry_title))
          .setText(hasTitle ? entry.title.trim() : untitled);
      TextView preview = row.findViewById(R.id.text_day_entry_preview);
      String text = entry.preview == null ? "" : entry.preview.trim().replace('\n', ' ');
      preview.setText(text);
      preview.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
      row.setOnClickListener(v -> go(CalendarFragmentDirections.viewEntryAction(entry.id)));
      mRows.addView(row);
    }

    if (mFolders == null) {
      mWrite.setEnabled(false);
      return;
    }
    String monthTitle = DateLabels.monthYear(mMonth, mYear, Locale.getDefault());
    if (CalendarViewModel.findFolder(mFolders, mYear, mMonth) != null) {
      mHint.setVisibility(View.GONE);
      mWrite.setText(n == 0 ? R.string.calendar_write_for_day : R.string.calendar_write_another);
    } else {
      mHint.setVisibility(View.VISIBLE);
      mHint.setText(getString(R.string.calendar_create_month_hint, monthTitle));
      mWrite.setText(getString(R.string.calendar_create_month, monthTitle));
    }
    mWrite.setEnabled(!mCreating);
  }

  /** Opens the editor for this day, creating the month folder first if needed. */
  private void write() {
    if (mCreating || mFolders == null) return;
    DiaryEntry folder = CalendarViewModel.findFolder(mFolders, mYear, mMonth);
    if (folder != null) {
      openEditor(folder);
      return;
    }
    mCreating = true;
    mWrite.setEnabled(false);
    DiaryEntry newFolder = new DiaryEntry(); // the default group makes it a month folder
    newFolder.setYear(mYear);
    newFolder.setMonth(mMonth);
    mViewModel.insert(newFolder, new DiaryRepository.ResultCallback<DiaryEntry>() {
      @Override
      public void onSuccess(DiaryEntry inserted) {
        if (isAdded()) openEditor(inserted);
      }

      @Override
      public void onError(Exception e) {
        mCreating = false;
        if (!isAdded() || getView() == null) return;
        render();
        mHint.setVisibility(View.VISIBLE);
        mHint.setText(R.string.month_save_failed);
      }
    });
  }

  private void openEditor(@NonNull DiaryEntry folder) {
    CalendarFragmentDirections.AddEntryAction action = CalendarFragmentDirections.addEntryAction(folder.getId());
    action.setDay(mDay);
    go(action);
  }

  /** Closes the sheet, then navigates from the calendar screen. */
  private void go(@NonNull NavDirections directions) {
    Fragment calendar = getParentFragment();
    if (calendar == null || isStateSaved()) return;
    dismissNow();
    NavHelper.navigate(calendar, directions);
  }
}
