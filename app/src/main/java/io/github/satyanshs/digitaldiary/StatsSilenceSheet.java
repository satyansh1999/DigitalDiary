package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import java.util.Locale;
import java.util.UUID;

/**
 * The longest silence of Statistics: how long it is in full, with the entry before it and the
 * entry after it. A tap opens the entry.
 */
public class StatsSilenceSheet extends SecureBottomSheet {

  private static final String ARG_FROM = "from", ARG_TO = "to";
  private static final String ARG_BEFORE = "before", ARG_AFTER = "after";

  @NonNull
  static StatsSilenceSheet newInstance(@NonNull DiaryStats stats) {
    Bundle args = new Bundle();
    if (stats.silence != null) {
      args.putLong(ARG_FROM, stats.silence.wholeFrom);
      args.putLong(ARG_TO, stats.silence.wholeTo);
    }
    args.putSerializable(ARG_BEFORE, stats.entryBeforeSilence);
    args.putSerializable(ARG_AFTER, stats.entryAfterSilence);
    StatsSilenceSheet sheet = new StatsSilenceSheet();
    sheet.setArguments(args);
    return sheet;
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_stats_silence, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    Bundle args = requireArguments();
    long from = args.getLong(ARG_FROM), to = args.getLong(ARG_TO);
    int days = (int) (to - from + 1);
    ((TextView) view.findViewById(R.id.text_silence_title)).setText(
        getResources().getQuantityString(R.plurals.stats_silence_title, days, days));
    StatsLabels labels = new StatsLabels(getResources());
    String first = labels.date(Days.fromEpochDay(from)), last = labels.date(Days.fromEpochDay(to));
    ((TextView) view.findViewById(R.id.text_silence_dates)).setText(
        days == 1 ? first : getString(R.string.stats_from_to, first, last));
    showEntry(view.findViewById(R.id.row_silence_before), R.string.stats_silence_before,
        (UUID) args.getSerializable(ARG_BEFORE));
    showEntry(view.findViewById(R.id.row_silence_after), R.string.stats_silence_after,
        (UUID) args.getSerializable(ARG_AFTER));
  }

  /** @param id null while the silence goes on */
  private void showEntry(@NonNull View row, int heading, @Nullable UUID id) {
    ((TextView) row.findViewById(R.id.text_silence_entry_heading)).setText(heading);
    TextView title = row.findViewById(R.id.text_silence_entry_title);
    TextView date = row.findViewById(R.id.text_silence_entry_date);
    if (id == null) {
      title.setText(R.string.stats_silence_no_after);
      date.setVisibility(View.GONE);
      return;
    }
    new ViewModelProvider(this).get(AppViewModel.class).getEntry(id)
        .observe(getViewLifecycleOwner(), entry -> {
          row.setVisibility(entry == null ? View.GONE : View.VISIBLE); // deleted meanwhile
          if (entry == null) return;
          String name = entry.getDesc() == null ? "" : entry.getDesc().trim();
          title.setText(name.isEmpty() ? getString(R.string.entry_untitled) : name);
          date.setText(DateLabels.mediumDate(entry.getYear(), entry.getMonth(), entry.getDay(),
              Locale.getDefault()));
          row.setOnClickListener(v -> open(id));
        });
  }

  private void open(@NonNull UUID id) {
    Fragment screen = getParentFragment();
    if (screen == null || isStateSaved()) return;
    dismissNow();
    NavHelper.navigate(screen, StatsFragmentDirections.viewEntryAction(id));
  }
}
