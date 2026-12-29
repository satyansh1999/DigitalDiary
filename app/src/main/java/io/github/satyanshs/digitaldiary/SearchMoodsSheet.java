package io.github.satyanshs.digitaldiary;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;

/**
 * The moods to search for (child of {@link SearchFragment}): the five faces, best first, and "No
 * mood". An entry needs one of those ticked. Every change applies at once.
 */
public class SearchMoodsSheet extends SecureBottomSheet {

  private SearchViewModel mSearch;

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_search_moods, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mSearch = new ViewModelProvider(requireParentFragment()).get(SearchViewModel.class);
    ViewGroup rows = view.findViewById(R.id.rows_search_moods);
    SearchChips.Texts texts = SearchChips.of(getResources());
    ColorStateList tint = ColorStateList.valueOf(
        MaterialColors.getColor(rows, androidx.appcompat.R.attr.colorPrimary));
    for (int mood = DiaryEntry.MOOD_MAX; mood >= SearchFilter.NO_MOOD; mood--) {
      CheckBox box = (CheckBox) LayoutInflater.from(rows.getContext())
          .inflate(R.layout.item_search_check, rows, false);
      box.setText(SearchChips.mood(mood, texts));
      if (mood != SearchFilter.NO_MOOD) {
        TextViewCompat.setCompoundDrawablesRelativeWithIntrinsicBounds(
            box, MoodPicker.iconFor(mood), 0, 0, 0);
        TextViewCompat.setCompoundDrawableTintList(box, tint);
      }
      box.setChecked(mSearch.getFilter().moods.contains(mood));
      Integer value = mood;
      box.setOnClickListener(v -> {
        List<Integer> moods = new ArrayList<>(mSearch.getFilter().moods);
        moods.remove(value);
        if (box.isChecked()) moods.add(value);
        mSearch.setFilter(mSearch.getFilter().withMoods(moods));
      });
      rows.addView(box);
    }
    view.findViewById(R.id.button_search_moods_done).setOnClickListener(v -> dismiss());
  }
}
