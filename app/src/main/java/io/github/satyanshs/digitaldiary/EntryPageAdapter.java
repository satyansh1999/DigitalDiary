package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.ActionMode;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.widget.TextViewCompat;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The pages of the reading screen, one per entry: full date ("Sunday, 20 December 2026"), title, a
 * meta line (mood, word count, reading time), the tags as chips and the text. Title and text are
 * selectable.
 *
 * <p>A page loads its entry only while it is attached (the one shown and its neighbours). That is
 * also what keeps the text selectable: a TextView that gets its text while it isn't attached to
 * the window refuses to select.
 */
class EntryPageAdapter extends RecyclerView.Adapter<EntryPageAdapter.PageHolder> {

  /** What the pages need from the screen. */
  interface Host {
    @NonNull
    LiveData<DiaryEntry> getEntry(@NonNull UUID id);

    void onTagClicked(@NonNull String tag);

    /** Text is being selected (true), or no longer. */
    void onSelecting(boolean selecting);
  }

  private final LifecycleOwner mOwner;
  private final Host mHost;
  private List<UUID> mIds = Collections.emptyList();

  EntryPageAdapter(@NonNull LifecycleOwner owner, @NonNull Host host) {
    mOwner = owner;
    mHost = host;
  }

  @SuppressWarnings("NotifyDataSetChanged") // the order can change anywhere
  void setIds(@NonNull List<UUID> ids) {
    if (ids.equals(mIds)) return;
    mIds = ids;
    notifyDataSetChanged();
  }

  @Override
  public int getItemCount() {
    return mIds.size();
  }

  @NonNull
  @Override
  public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    return new PageHolder(LayoutInflater.from(parent.getContext())
        .inflate(R.layout.item_entry_page, parent, false));
  }

  @Override
  public void onBindViewHolder(@NonNull PageHolder holder, int position) {
    holder.bind(mIds.get(position));
  }

  @Override
  public void onViewAttachedToWindow(@NonNull PageHolder holder) {
    holder.start();
  }

  @Override
  public void onViewDetachedFromWindow(@NonNull PageHolder holder) {
    holder.stop();
  }

  class PageHolder extends RecyclerView.ViewHolder implements ActionMode.Callback {
    private final View mContent;
    private final TextView mDate, mTitle, mMeta, mBody;
    private final ChipGroup mTags;
    /** Tags shown, to skip rebuilding the chips when they did not change. */
    private List<String> mShownTags = Collections.emptyList();
    private UUID mId;
    @Nullable private LiveData<DiaryEntry> mEntry;
    private final Observer<DiaryEntry> mObserver = entry -> {
      if (entry != null) show(entry); // else not loaded yet, or just deleted
    };

    PageHolder(@NonNull View itemView) {
      super(itemView);
      mContent = itemView.findViewById(R.id.content_entry);
      mDate = itemView.findViewById(R.id.text_entry_date);
      mTitle = itemView.findViewById(R.id.text_entry_title);
      mMeta = itemView.findViewById(R.id.text_entry_meta);
      mTags = itemView.findViewById(R.id.chips_tags);
      mBody = itemView.findViewById(R.id.text_entry_body);
      mTitle.setCustomSelectionActionModeCallback(this);
      mBody.setCustomSelectionActionModeCallback(this);
    }

    void bind(@NonNull UUID id) {
      if (!id.equals(mId)) {
        mContent.setVisibility(View.INVISIBLE); // still the text of another entry
        itemView.scrollTo(0, 0);
      }
      mId = id;
      if (itemView.isAttachedToWindow()) start();
    }

    void start() {
      stop();
      mEntry = mHost.getEntry(mId);
      mEntry.observe(mOwner, mObserver);
    }

    void stop() {
      if (mEntry != null) mEntry.removeObserver(mObserver);
      mEntry = null;
    }

    private void show(@NonNull DiaryEntry entry) {
      Context context = itemView.getContext();
      Locale locale = Locale.getDefault();
      mDate.setText(DateLabels.fullDate(entry.getYear(), entry.getMonth(), entry.getDay(), locale));
      String title = entry.getDesc() == null ? "" : entry.getDesc().trim();
      setText(mTitle, title.isEmpty() ? context.getString(R.string.entry_untitled) : title);
      String text = entry.getText() == null ? "" : entry.getText();
      setText(mBody, text);
      mBody.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
      showMeta(entry.getMood(), WordCount.count(text), locale);
      showTags(Tags.of(entry));
      mContent.setVisibility(View.VISIBLE);
    }

    /** Leaves an unchanged text alone, so starring an entry doesn't end a selection. */
    private void setText(@NonNull TextView view, @NonNull String text) {
      if (!text.contentEquals(view.getText())) view.setText(text);
    }

    /** "Good · 312 words · 2 min read" with the mood face; just the words line without a mood. */
    private void showMeta(@Nullable Integer mood, int words, @NonNull Locale locale) {
      Context context = itemView.getContext();
      String text = "";
      String spoken = "";
      if (mood != null) {
        text = context.getString(MoodPicker.labelFor(mood));
        spoken = context.getString(R.string.mood_value_description, text);
      }
      if (words > 0) {
        String count = context.getResources().getQuantityString(R.plurals.word_count, words,
            String.format(locale, "%,d", words));
        int minutes = WordCount.readingMinutes(words);
        String time = context.getResources().getQuantityString(R.plurals.reading_time, minutes, minutes);
        String wordsAndTime = context.getString(R.string.entry_meta_separator, count, time);
        text = text.isEmpty() ? wordsAndTime
            : context.getString(R.string.entry_meta_separator, text, wordsAndTime);
        spoken += (spoken.isEmpty() ? "" : ", ") + count + ", " + time;
      }
      mMeta.setText(text);
      mMeta.setContentDescription(spoken);
      mMeta.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
      Drawable face = null;
      Drawable icon = mood == null ? null
          : AppCompatResources.getDrawable(context, MoodPicker.iconFor(mood));
      if (icon != null) {
        face = DrawableCompat.wrap(icon).mutate();
        int size = Math.round(20 * context.getResources().getDisplayMetrics().density);
        face.setBounds(0, 0, size, size);
        DrawableCompat.setTint(face,
            MaterialColors.getColor(mMeta, androidx.appcompat.R.attr.colorPrimary));
      }
      TextViewCompat.setCompoundDrawablesRelative(mMeta, face, null, null, null);
    }

    /** One chip per tag; tapping it searches for the tag. */
    private void showTags(@NonNull List<String> tags) {
      if (tags.equals(mShownTags)) return;
      mShownTags = tags;
      mTags.removeAllViews();
      Context context = itemView.getContext();
      LayoutInflater inflater = LayoutInflater.from(context);
      for (String tag : tags) {
        Chip chip = (Chip) inflater.inflate(R.layout.item_entry_tag, mTags, false);
        chip.setText(tag);
        chip.setContentDescription(context.getString(R.string.tag_search_description, tag));
        chip.setOnClickListener(v -> mHost.onTagClicked(tag));
        mTags.addView(chip);
      }
      mTags.setVisibility(tags.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // Selecting text: the menu with Copy and so on stays as it is.

    @Override
    public boolean onCreateActionMode(ActionMode mode, Menu menu) {
      mHost.onSelecting(true);
      return true;
    }

    @Override
    public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
      return false;
    }

    @Override
    public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
      return false;
    }

    @Override
    public void onDestroyActionMode(ActionMode mode) {
      mHost.onSelecting(false);
    }
  }
}
