package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * A list that belongs to a card of Statistics: all tags of the period, where a tap opens the
 * entries, or the hidden words, where a tap shows the word again.
 */
public class StatsListSheet extends SecureBottomSheet {

  private static final String ARG_WORDS = "words";

  private static final class Row {
    final String text;
    final String detail;
    final String description;
    final Runnable open;

    Row(@NonNull String text, @NonNull String detail, @NonNull String description, @NonNull Runnable open) {
      this.text = text;
      this.detail = detail;
      this.description = description;
      this.open = open;
    }
  }

  private final Rows mAdapter = new Rows();

  @NonNull
  static StatsListSheet allTags() {
    return newInstance(false);
  }

  @NonNull
  static StatsListSheet hiddenWords() {
    return newInstance(true);
  }

  @NonNull
  private static StatsListSheet newInstance(boolean words) {
    Bundle args = new Bundle();
    args.putBoolean(ARG_WORDS, words);
    StatsListSheet sheet = new StatsListSheet();
    sheet.setArguments(args);
    return sheet;
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_stats_list, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    StatsViewModel state = new ViewModelProvider(requireParentFragment()).get(StatsViewModel.class);
    ((RecyclerView) view.findViewById(R.id.list_stats)).setAdapter(mAdapter);
    TextView title = view.findViewById(R.id.text_stats_list_title);
    if (requireArguments().getBoolean(ARG_WORDS)) {
      title.setText(R.string.stats_hidden_words_title);
      state.getHiddenWords().observe(getViewLifecycleOwner(), words -> showWords(state, words));
    } else {
      title.setText(R.string.stats_all_tags);
      view.findViewById(R.id.text_stats_list_hint).setVisibility(View.GONE);
      state.getStats().observe(getViewLifecycleOwner(), this::showTags);
    }
  }

  private void showWords(@NonNull StatsViewModel state, @NonNull Set<String> words) {
    if (words.isEmpty()) {
      dismissAllowingStateLoss();
      return;
    }
    List<String> sorted = new ArrayList<>(words);
    Collections.sort(sorted);
    List<Row> rows = new ArrayList<>();
    for (String word : sorted) {
      rows.add(new Row(word, "", getString(R.string.stats_show_word, word),
          () -> state.setWordHidden(word, false)));
    }
    mAdapter.show(rows);
  }

  private void showTags(@NonNull DiaryStats stats) {
    List<Row> rows = new ArrayList<>();
    for (DiaryStats.TagCount tag : stats.tags) {
      String count = getResources().getQuantityString(R.plurals.entry_count, tag.entries, tag.entries);
      rows.add(new Row(tag.tag, count, tag.tag + ", " + count, () -> {
        StatsFragment screen = (StatsFragment) requireParentFragment();
        if (isStateSaved()) return;
        dismissNow();
        screen.onOpenEntries(StatsCards.tagFilter(tag).withDates(stats.from, stats.to));
      }));
    }
    mAdapter.show(rows);
  }

  private static final class Holder extends RecyclerView.ViewHolder {
    Holder(@NonNull View view) {
      super(view);
    }
  }

  private static final class Rows extends RecyclerView.Adapter<Holder> {
    private List<Row> mRows = Collections.emptyList();

    @android.annotation.SuppressLint("NotifyDataSetChanged") // rare, and the lists are short
    void show(@NonNull List<Row> rows) {
      mRows = rows;
      notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new Holder(LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_stats_list, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
      Row row = mRows.get(position);
      ((TextView) holder.itemView.findViewById(R.id.text_stats_list_text)).setText(row.text);
      ((TextView) holder.itemView.findViewById(R.id.text_stats_list_detail)).setText(row.detail);
      holder.itemView.setContentDescription(row.description);
      holder.itemView.setOnClickListener(v -> row.open.run());
    }

    @Override
    public int getItemCount() {
      return mRows.size();
    }
  }
}
