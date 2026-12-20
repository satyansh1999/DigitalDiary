package io.github.satyanshs.digitaldiary;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.os.Bundle;
import android.widget.Button;

import java.util.Calendar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;


/**
 * Date picker dialog opened from {@link DayEditFragment}'s date button (nav_graph
 * {@code datePickerAction}, a {@code <dialog>} destination).
 *
 * <p>It does not return a result through the Navigation/Fragment result APIs. Instead, when the
 * user picks a date it writes directly into the static fields {@link DayEditFragment#day},
 * {@link DayEditFragment#month} (0-based) and {@link DayEditFragment#year}, and updates the
 * date button's label by looking it up in the host Activity's view hierarchy.
 */
// NOTE: tightly coupled to DayEditFragment through static fields and a view id. The
//  nav argument "edit" passed to this dialog is never read. A Fragment Result API
//  (setFragmentResult) or the back-stack SavedStateHandle would be cleaner.
public class DatePickerFragment extends DialogFragment {
  private Calendar calendar;
  /** {@link DayEditFragment}'s date button, found through the Activity (both share its view tree). */
  private Button mEditDate;

  /**
   * Starts the calendar on the date DayEditFragment currently shows (its static fields; the
   * entry's date in edit mode, today in add mode). Falls back to today if they were never set.
   */
  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    calendar = Calendar.getInstance();
    if (DayEditFragment.year > 0) {
      calendar.set(DayEditFragment.year, DayEditFragment.month, DayEditFragment.day);
    }
    mEditDate = requireActivity().findViewById(R.id.btn_entry_date);
  }

  /**
   * Builds a {@link DatePickerDialog} that opens on the currently selected date (see
   * {@link #onCreate}). On selection it stores the date in DayEditFragment's static fields and
   * shows it as {@code d-M-yyyy} (month shown 1-based).
   */
  @NonNull
  @Override
  public Dialog onCreateDialog(Bundle savedInstanceState) {
    return new DatePickerDialog(requireContext(), (dp, y, m, d) -> {
      // m is 0-based (Calendar convention), matching DiaryEntry.month.
      DayEditFragment.day = d;
      DayEditFragment.month = m;
      DayEditFragment.year = y;

      String str = d + "-" + (m+1) + "-" + y;
      mEditDate.setText(str);
    }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH));
  }
}
