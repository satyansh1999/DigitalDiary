package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import java.util.List;
import java.util.Locale;

/**
 * Cards of the entries found: date, star, mood, the whole title, the text around the first match
 * and the tags. Matches of the search text are highlighted.
 */
class SearchResultAdapter extends RecyclerView.Adapter<SearchResultAdapter.ResultHolder> {

  interface OnOpen {
    void onOpen(@NonNull EntryRow entry);
  }

  private final OnOpen mOnOpen;
  @Nullable private SearchViewModel.Results mResults;

  SearchResultAdapter(@NonNull OnOpen onOpen) {
    mOnOpen = onOpen;
    // The list is filled a little after the view was created again; keep its position until then.
    setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
  }

  /** @return true if they replace those of another search, so the list should start at the top */
  @SuppressWarnings("NotifyDataSetChanged") // every row depends on the search text
  boolean show(@NonNull SearchViewModel.Results results) {
    boolean another = mResults != null
        && !(mResults.request.query.equals(results.request.query)
        && mResults.request.filter.equals(results.request.filter));
    mResults = results;
    notifyDataSetChanged();
    return another;
  }

  @Override
  public int getItemCount() {
    return mResults == null ? 0 : mResults.rows.size();
  }

  @NonNull
  @Override
  public ResultHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    return new ResultHolder(LayoutInflater.from(parent.getContext())
        .inflate(R.layout.item_search_result, parent, false));
  }

  @Override
  public void onBindViewHolder(@NonNull ResultHolder holder, int position) {
    if (mResults != null) holder.bind(mResults.rows.get(position), mResults.request);
  }

  class ResultHolder extends RecyclerView.ViewHolder {
    private final TextView mDate, mTitle, mSnippet, mTags;
    private final ImageView mMood;
    private final View mStar;
    private EntryRow mEntry;

    ResultHolder(@NonNull View itemView) {
      super(itemView);
      mDate = itemView.findViewById(R.id.text_result_date);
      mMood = itemView.findViewById(R.id.image_result_mood);
      mStar = itemView.findViewById(R.id.image_result_favourite);
      mTitle = itemView.findViewById(R.id.text_result_title);
      mSnippet = itemView.findViewById(R.id.text_result_snippet);
      mTags = itemView.findViewById(R.id.text_result_tags);
      itemView.setOnClickListener(v -> mOnOpen.onOpen(mEntry));
    }

    void bind(@NonNull EntryRow entry, @NonNull SearchViewModel.Request request) {
      mEntry = entry;
      Context context = itemView.getContext();
      mDate.setText(
          DateLabels.mediumDate(entry.year, entry.month, entry.day, Locale.getDefault()));
      mStar.setVisibility(entry.favorite ? View.VISIBLE : View.GONE);
      mMood.setVisibility(entry.mood == null ? View.GONE : View.VISIBLE);
      if (entry.mood != null) {
        mMood.setImageResource(MoodPicker.iconFor(entry.mood));
        mMood.setContentDescription(context.getString(R.string.mood_value_description,
            context.getString(MoodPicker.labelFor(entry.mood))));
      }

      String title = entry.title == null ? "" : entry.title.trim();
      if (title.isEmpty()) {
        mTitle.setText(R.string.entry_untitled);
      } else {
        mTitle.setText(highlighted(mTitle, SearchSnippet.whole(title, request.query)));
      }

      String word = request.filter.word;
      SearchSnippet snippet = word != null && request.query.trim().isEmpty()
          ? SearchSnippet.ofWord(entry.text, word) : SearchSnippet.of(entry.text, request.query);
      mSnippet.setVisibility(snippet.text.trim().isEmpty() ? View.GONE : View.VISIBLE);
      mSnippet.setText(highlighted(mSnippet, snippet));

      List<String> tags = entry.allTags();
      mTags.setVisibility(tags.isEmpty() ? View.GONE : View.VISIBLE);
      String joined = SearchChips.join(tags);
      mTags.setText(joined);
      mTags.setContentDescription(context.getString(R.string.search_result_tags, joined));
    }
  }

  /** Marks the match in the theme's primary-container colours, which suit every palette. */
  @NonNull
  private static CharSequence highlighted(@NonNull View themed, @NonNull SearchSnippet snippet) {
    if (!snippet.hasMatch() || snippet.matchStart >= snippet.matchEnd) return snippet.text;
    SpannableString text = new SpannableString(snippet.text);
    Object[] marks = {
        new BackgroundColorSpan(MaterialColors.getColor(themed,
            com.google.android.material.R.attr.colorPrimaryContainer)),
        new ForegroundColorSpan(MaterialColors.getColor(themed,
            com.google.android.material.R.attr.colorOnPrimaryContainer)),
        new StyleSpan(Typeface.BOLD)};
    for (Object mark : marks) {
      text.setSpan(mark, snippet.matchStart, snippet.matchEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    return text;
  }
}
