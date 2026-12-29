package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import java.util.List;
import java.util.Locale;

/**
 * The dates to search in (child of {@link SearchFragment}): any time, this month, this year, every
 * other year with entries, or own dates. A tap applies the choice and closes the sheet.
 */
public class SearchDatesSheet extends SecureBottomSheet {

  private SearchViewModel mSearch;
  private RadioGroup mRows;

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_search_dates, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mSearch = new ViewModelProvider(requireParentFragment()).get(SearchViewModel.class);
    mRows = view.findViewById(R.id.rows_search_dates);
    mSearch.getChoices().observe(getViewLifecycleOwner(), choices -> showRows(choices.years));
  }

  private void showRows(@NonNull List<Integer> years) {
    SearchFilter filter = mSearch.getFilter();
    List<DateChoice> choices = DateChoice.all(years, Days.today());
    DateChoice chosen = DateChoice.chosen(choices, filter);
    mRows.removeAllViews();
    for (DateChoice choice : choices) {
      RadioButton row = (RadioButton) LayoutInflater.from(mRows.getContext())
          .inflate(R.layout.item_search_date, mRows, false);
      row.setId(View.generateViewId());
      row.setText(label(choice, choice == chosen, filter));
      mRows.addView(row);
      if (choice == chosen) mRows.check(row.getId());
      row.setOnClickListener(v -> choose(choice));
    }
  }

  @NonNull
  private String label(@NonNull DateChoice choice, boolean chosen, @NonNull SearchFilter filter) {
    switch (choice.kind) {
      case ANY:
        return getString(R.string.search_dates_any);
      case THIS_MONTH:
        return getString(R.string.search_dates_this_month,
            DateLabels.monthYear(choice.month, choice.year, Locale.getDefault()));
      case THIS_YEAR:
        return getString(R.string.search_dates_this_year, String.valueOf(choice.year));
      case YEAR:
        return String.valueOf(choice.year);
      default:
        return !chosen ? getString(R.string.search_dates_own)
            : getString(R.string.search_dates_own_value, SearchChips.dates(filter,
                SearchChips.of(getResources()), Locale.getDefault()));
    }
  }

  private void choose(@NonNull DateChoice choice) {
    if (isStateSaved()) return;
    if (choice.kind == DateChoice.Kind.OWN) {
      ((SearchFragment) requireParentFragment()).pickOwnDates();
    } else {
      mSearch.setFilter(choice.applyTo(mSearch.getFilter()));
    }
    dismiss();
  }
}
