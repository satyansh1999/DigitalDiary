package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * Bottom sheet behind the home screen's look back line: entries of this day in earlier years, of
 * this week in earlier years, and a random entry with a button for another one ({@link LookBack}).
 * Each entry is a card; a tap closes the sheet and reads it. The random entry survives rotation; the last
 * ones shown are remembered by id ({@link HomePrefs}).
 */
public class LookBackSheet extends SecureBottomSheet {
  static final String TAG = "look_back_sheet";
  private static final String STATE_RANDOM = "random_id";
  /** Characters of the text that are used for the card. */
  private static final int PREVIEW_LENGTH = 200;

  private final Random mRandom = new Random();
  private HomePrefs mPrefs;
  private AppViewModel mViewModel;
  private List<EntryRow> mRows = Collections.emptyList();
  /** The random entry shown, or null before the first one. */
  @Nullable
  private UUID mRandomId;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mPrefs = new HomePrefs(requireContext());
    String id = savedInstanceState == null ? null : savedInstanceState.getString(STATE_RANDOM);
    if (id != null) mRandomId = UUID.fromString(id);
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    if (mRandomId != null) outState.putString(STATE_RANDOM, mRandomId.toString());
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_look_back, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    view.findViewById(R.id.button_look_back_another).setOnClickListener(v -> {
      chooseRandom();
      showRandom();
      View row = ((ViewGroup) view.findViewById(R.id.rows_look_back_random)).getChildAt(0);
      if (row != null) row.announceForAccessibility(row.getContentDescription());
    });
    mViewModel.getRows().observe(getViewLifecycleOwner(), rows -> {
      mRows = rows;
      showEarlierYears();
      if (findRandom() == null) chooseRandom();
      showRandom();
    });
  }

  private void showEarlierYears() {
    int today = Days.today();
    LookBack lookBack = new LookBack(today);
    List<EntryRow> thisDay = new ArrayList<>();
    List<EntryRow> thisWeek = new ArrayList<>();
    // Newest first; the rows come oldest first.
    for (int i = mRows.size() - 1; i >= 0; i--) {
      EntryRow row = mRows.get(i);
      int part = lookBack.partOf(row.date());
      if (part == LookBack.THIS_DAY) thisDay.add(row);
      else if (part == LookBack.THIS_WEEK) thisWeek.add(row);
    }
    View view = requireView();
    ViewGroup dayRows = view.findViewById(R.id.rows_look_back_day);
    dayRows.removeAllViews();
    for (EntryRow row : thisDay) {
      int years = Days.year(today) - row.year;
      addEntry(dayRows, row,
          getResources().getQuantityString(R.plurals.look_back_years_ago, years, years));
    }
    ViewGroup weekRows = view.findViewById(R.id.rows_look_back_week);
    weekRows.removeAllViews();
    for (EntryRow row : thisWeek) addEntry(weekRows, row, date(row));
    view.findViewById(R.id.part_look_back_day)
        .setVisibility(thisDay.isEmpty() ? View.GONE : View.VISIBLE);
    view.findViewById(R.id.part_look_back_week)
        .setVisibility(thisWeek.isEmpty() ? View.GONE : View.VISIBLE);
  }

  private void chooseRandom() {
    List<UUID> all = new ArrayList<>(mRows.size());
    for (EntryRow row : mRows) all.add(row.id);
    List<UUID> recent = mPrefs.recentRandom();
    mRandomId = LookBack.random(all, recent, mRandom);
    if (mRandomId != null) mPrefs.setRecentRandom(LookBack.remember(recent, mRandomId));
  }

  @Nullable
  private EntryRow findRandom() {
    for (EntryRow row : mRows) {
      if (row.id.equals(mRandomId)) return row;
    }
    return null;
  }

  private void showRandom() {
    View view = requireView();
    ViewGroup rows = view.findViewById(R.id.rows_look_back_random);
    rows.removeAllViews();
    EntryRow row = findRandom();
    view.findViewById(R.id.part_look_back_random)
        .setVisibility(row == null ? View.GONE : View.VISIBLE);
    if (row != null) addEntry(rows, row, date(row));
    view.findViewById(R.id.button_look_back_another).setEnabled(mRows.size() > 1);
  }

  @NonNull
  private static String date(@NonNull EntryRow row) {
    return DateLabels.mediumDate(row.year, row.month, row.day, Locale.getDefault());
  }

  private void addEntry(@NonNull ViewGroup parent, @NonNull EntryRow entry, @NonNull String when) {
    View row = LayoutInflater.from(parent.getContext())
        .inflate(R.layout.item_look_back_entry, parent, false);
    String title = title(entry);
    ((TextView) row.findViewById(R.id.text_look_back_when)).setText(when);
    ((TextView) row.findViewById(R.id.text_look_back_entry)).setText(title);
    TextView preview = row.findViewById(R.id.text_look_back_preview);
    preview.setText(start(entry));
    boolean hasTitle = entry.title != null && !entry.title.trim().isEmpty();
    preview.setVisibility(hasTitle && preview.length() > 0 ? View.VISIBLE : View.GONE);
    String description = getString(R.string.look_back_entry_description, when, title);
    if (entry.mood != null && DiaryEntry.isValidMood(entry.mood)) {
      ImageView mood = row.findViewById(R.id.image_look_back_mood);
      mood.setImageDrawable(MoodColours.face(mood.getContext(), entry.mood));
      mood.setVisibility(View.VISIBLE);
      description += ", " + getString(MoodPicker.labelFor(entry.mood));
    }
    row.setContentDescription(description);
    row.setOnClickListener(v -> read(entry.id));
    parent.addView(row);
  }

  /** The title, else the start of the text, else "Untitled". */
  @NonNull
  private String title(@NonNull EntryRow entry) {
    if (entry.title != null && !entry.title.trim().isEmpty()) return entry.title.trim();
    String text = start(entry);
    return text.isEmpty() ? getString(R.string.entry_untitled) : text;
  }

  /** The beginning of the text on one line, "" if there is none. */
  @NonNull
  private static String start(@NonNull EntryRow entry) {
    String text = entry.text == null ? "" : entry.text.trim();
    return text.substring(0, Math.min(PREVIEW_LENGTH, text.length())).replace('\n', ' ');
  }

  /** Closes the sheet, then opens the entry from the home screen. */
  private void read(@NonNull UUID entryId) {
    Fragment home = getParentFragment();
    if (home == null || isStateSaved()) return;
    dismissNow();
    NavHelper.navigate(home, MonthFragmentDirections.viewEntryAction(entryId));
  }
}
