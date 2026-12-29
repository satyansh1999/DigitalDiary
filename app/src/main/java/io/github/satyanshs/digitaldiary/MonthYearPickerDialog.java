package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.NumberPicker;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import java.util.Locale;

/**
 * "Go to month" dialog of the calendar screen: a month wheel (localised names) and a year wheel
 * (1-9999); in the calendar's year view only the year ("Go to year"). The choice is delivered to
 * the parent FragmentManager under {@link CalendarFragment#REQUEST_PICK_MONTH}; read it with
 * {@link #year} / {@link #month}.
 * Rotation-safe (DialogFragment, the wheels' values are saved) and secure
 * ({@link SecureDialogFragment}).
 */
public class MonthYearPickerDialog extends SecureDialogFragment {
  static final String TAG = "calendar_month_year_picker";
  private static final String ARG_YEAR = "year";
  private static final String ARG_MONTH = "month";
  private static final String ARG_YEAR_ONLY = "year_only";

  private NumberPicker mMonthPicker;
  private NumberPicker mYearPicker;

  @NonNull
  static MonthYearPickerDialog newInstance(int year, int month, boolean yearOnly) {
    MonthYearPickerDialog dialog = new MonthYearPickerDialog();
    Bundle args = new Bundle();
    args.putInt(ARG_YEAR, year);
    args.putInt(ARG_MONTH, month);
    args.putBoolean(ARG_YEAR_ONLY, yearOnly);
    dialog.setArguments(args);
    return dialog;
  }

  /** @return the year of a result. */
  static int year(@NonNull Bundle result) {
    return result.getInt(ARG_YEAR);
  }

  /** @return the 0-based month of a result. */
  static int month(@NonNull Bundle result) {
    return result.getInt(ARG_MONTH);
  }

  /** Shows the dialog unless it is already showing or the state is saved. */
  void showOnce(@NonNull FragmentManager fm) {
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) return;
    show(fm, TAG);
  }

  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    Bundle source = savedInstanceState != null ? savedInstanceState : requireArguments();
    View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_month_year_picker, null);
    mMonthPicker = view.findViewById(R.id.picker_month);
    mYearPicker = view.findViewById(R.id.picker_year);

    Locale locale = Locale.getDefault();
    String[] months = new String[12];
    for (int i = 0; i < 12; i++) months[i] = DateLabels.monthName(i, locale);
    mMonthPicker.setMinValue(0);
    mMonthPicker.setMaxValue(11);
    mMonthPicker.setDisplayedValues(months);
    mMonthPicker.setValue(source.getInt(ARG_MONTH));
    mMonthPicker.setContentDescription(getString(R.string.calendar_pick_month_label));
    mYearPicker.setMinValue(1);
    mYearPicker.setMaxValue(9999);
    mYearPicker.setWrapSelectorWheel(false);
    mYearPicker.setValue(source.getInt(ARG_YEAR));
    mYearPicker.setContentDescription(getString(R.string.year_label));

    boolean yearOnly = requireArguments().getBoolean(ARG_YEAR_ONLY);
    if (yearOnly) mMonthPicker.setVisibility(View.GONE);
    return Dialogs.builder(requireContext())
        .setTitle(yearOnly ? R.string.calendar_pick_year_title : R.string.calendar_pick_title)
        .setView(view)
        .setNegativeButton(R.string.action_cancel, null)
        .setPositiveButton(R.string.calendar_pick_go, (d, which) -> {
          Bundle result = new Bundle();
          result.putInt(ARG_YEAR, mYearPicker.getValue());
          result.putInt(ARG_MONTH, mMonthPicker.getValue());
          getParentFragmentManager().setFragmentResult(CalendarFragment.REQUEST_PICK_MONTH, result);
        })
        .create();
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    if (mMonthPicker != null) {
      outState.putInt(ARG_MONTH, mMonthPicker.getValue());
      outState.putInt(ARG_YEAR, mYearPicker.getValue());
    }
  }
}
