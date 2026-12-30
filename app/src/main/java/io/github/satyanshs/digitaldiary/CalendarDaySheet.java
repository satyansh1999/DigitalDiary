package io.github.satyanshs.digitaldiary;

import android.graphics.drawable.Drawable;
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
 * and a button to write one for that day ({@code addEntryAction}, argument {@code date}); its
 * month is created when the entry is saved.
 * Secure, rotation-safe (arguments only; the data is observed again).
 */
public class CalendarDaySheet extends SecureBottomSheet {
  static final String TAG = "calendar_day_sheet";
  private static final String ARG_YEAR = "year", ARG_MONTH = "month", ARG_DAY = "day";

  private AppViewModel mViewModel;
  private int mYear, mMonth, mDay;
  private List<EntryPreview> mEntries = Collections.emptyList();

  private TextView mCount;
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
    mRows = view.findViewById(R.id.rows_day_sheet);
    mWrite = view.findViewById(R.id.button_day_sheet_write);
    mWrite.setOnClickListener(v -> write());

    mViewModel.getEntryPreviewsInMonth(mYear, mMonth).observe(getViewLifecycleOwner(), rows -> {
      mEntries = CalendarFragment.entriesOn(rows, mDay);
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
      if (entry.mood != null && DiaryEntry.isValidMood(entry.mood)) {
        TextView mood = row.findViewById(R.id.text_day_entry_mood);
        int size = getResources().getDimensionPixelSize(R.dimen.calendar_legend_face);
        Drawable face = MoodColours.face(mood.getContext(), entry.mood);
        face.setBounds(0, 0, size, size);
        mood.setCompoundDrawablesRelative(face, null, null, null);
        mood.setText(MoodPicker.labelFor(entry.mood));
        mood.setVisibility(View.VISIBLE);
      }
      TextView preview = row.findViewById(R.id.text_day_entry_preview);
      String text = entry.preview == null ? "" : entry.preview.trim().replace('\n', ' ');
      preview.setText(text);
      preview.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
      row.setOnClickListener(v -> go(CalendarFragmentDirections.viewEntryAction(entry.id)));
      mRows.addView(row);
    }

    mWrite.setText(n == 0 ? R.string.calendar_write_for_day : R.string.calendar_write_another);
  }

  /** Opens the editor for a new entry on this day; its month is created when it is saved. */
  private void write() {
    CalendarFragmentDirections.AddEntryAction action = CalendarFragmentDirections.addEntryAction();
    action.setDate(Days.number(mYear, mMonth, mDay));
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
