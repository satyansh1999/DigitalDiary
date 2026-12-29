package io.github.satyanshs.digitaldiary;

import android.content.res.Configuration;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Locale;

/**
 * The home list ({@link MonthFragment}): the two cards, the draft and look back lines, then the
 * years with their months ({@link HomeRow}). It only shows rows; every tap goes to the
 * {@link Listener}. Everything a long press offers is also a named TalkBack action.
 */
final class HomeAdapter extends ListAdapter<HomeRow, HomeAdapter.Holder> {

  interface Listener {
    void onOpenCalendar();
    void onOpenStats();
    void onOpenDrafts();
    /** Long press on the draft line. */
    void onDiscardDraft();
    void onOpenLookBack();
    void onWriteFirstEntry();
    void onImport();
    void onToggleYear(int year, boolean open);
    void onNewMonth();
    void onYearMenu(@NonNull View anchor, int year);
    void onExportYear(int year);
    void onYearStats(int year);
    void onOpenMonth(@NonNull FolderSummary month);
    void onMonthMenu(@NonNull View anchor, @NonNull FolderSummary month);
  }

  /** The two cards stand side by side only if the screen is at least this wide for its font size. */
  private static final int SIDE_BY_SIDE_MIN_WIDTH = 300;

  private final Listener mListener;

  HomeAdapter(@NonNull Listener listener) {
    super(new DiffUtil.ItemCallback<HomeRow>() {
      @Override
      public boolean areItemsTheSame(@NonNull HomeRow a, @NonNull HomeRow b) {
        return a.isSameRow(b);
      }

      @Override
      public boolean areContentsTheSame(@NonNull HomeRow a, @NonNull HomeRow b) {
        return a.hasSameContent(b);
      }
    });
    mListener = listener;
    // The rows arrive after the view: keep the scroll position until then.
    setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
  }

  abstract static class Holder extends RecyclerView.ViewHolder {
    Holder(@NonNull ViewGroup parent, @LayoutRes int layout) {
      super(LayoutInflater.from(parent.getContext()).inflate(layout, parent, false));
    }

    abstract void bind(@NonNull HomeRow row);

    @NonNull
    Resources resources() {
      return itemView.getResources();
    }

    @NonNull
    String entryCount(int count) {
      return count == 0 ? resources().getString(R.string.entry_count_none)
          : resources().getQuantityString(R.plurals.entry_count, count, count);
    }
  }

  @Override
  public int getItemViewType(int position) {
    return getItem(position).type;
  }

  @NonNull
  @Override
  public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
    switch (type) {
      case HomeRow.SHORTCUTS: return new ShortcutsHolder(parent);
      case HomeRow.DRAFT: return new DraftHolder(parent);
      case HomeRow.LOOK_BACK: return new LookBackHolder(parent);
      case HomeRow.EMPTY: return new EmptyHolder(parent);
      case HomeRow.YEAR: return new YearHolder(parent);
      default: return new MonthHolder(parent);
    }
  }

  @Override
  public void onBindViewHolder(@NonNull Holder holder, int position) {
    holder.bind(getItem(position));
  }

  /** The Calendar and Statistics cards. */
  private final class ShortcutsHolder extends Holder {
    private final View mCalendar = itemView.findViewById(R.id.card_calendar);
    private final View mStats = itemView.findViewById(R.id.card_stats);
    private final TextView mDays = itemView.findViewById(R.id.text_calendar_days);
    private final TextView mStreak = itemView.findViewById(R.id.text_stats_streak);

    ShortcutsHolder(@NonNull ViewGroup parent) {
      super(parent, R.layout.item_home_shortcuts);
      mCalendar.setOnClickListener(v -> mListener.onOpenCalendar());
      mStats.setOnClickListener(v -> mListener.onOpenStats());
      Configuration config = resources().getConfiguration();
      if (config.screenWidthDp / config.fontScale < SIDE_BY_SIDE_MIN_WIDTH) stack();
    }

    private void stack() {
      ((LinearLayout) itemView).setOrientation(LinearLayout.VERTICAL);
      for (View card : new View[]{mCalendar, mStats}) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) card.getLayoutParams();
        params.width = LinearLayout.LayoutParams.MATCH_PARENT;
        params.height = LinearLayout.LayoutParams.WRAP_CONTENT;
        params.weight = 0;
        params.setMarginStart(0);
        params.topMargin = card == mStats
            ? resources().getDimensionPixelSize(R.dimen.list_spacing) : 0;
      }
    }

    @Override
    void bind(@NonNull HomeRow row) {
      Resources res = resources();
      mDays.setText(res.getQuantityString(R.plurals.home_calendar_days, row.count, row.count));
      mCalendar.setContentDescription(res.getQuantityString(
          R.plurals.home_calendar_description, row.count, row.count));
      mStreak.setText(row.streak == 0 ? res.getString(R.string.home_streak_none)
          : res.getString(R.string.home_streak, row.streak));
      mStats.setContentDescription(row.streak == 0
          ? res.getString(R.string.home_stats_description_none)
          : res.getQuantityString(R.plurals.home_stats_description, row.streak, row.streak));
    }
  }

  /** "Unsaved entry, 12 Dec" with Continue, or "2 drafts". */
  private final class DraftHolder extends Holder {
    private final TextView mText = itemView.findViewById(R.id.text_home_line);
    private final View mContinue = itemView.findViewById(R.id.button_home_line);
    private final View mChevron = itemView.findViewById(R.id.image_home_line_chevron);
    private int mDiscardAction = View.NO_ID;

    DraftHolder(@NonNull ViewGroup parent) {
      super(parent, R.layout.item_home_line);
      ((ImageView) itemView.findViewById(R.id.image_home_line)).setImageResource(R.drawable.ic_edit_note);
      itemView.setOnClickListener(v -> mListener.onOpenDrafts());
      mContinue.setOnClickListener(v -> mListener.onOpenDrafts());
    }

    @Override
    void bind(@NonNull HomeRow row) {
      boolean single = row.count == 1;
      mText.setText(row.text);
      mContinue.setVisibility(single ? View.VISIBLE : View.GONE);
      mChevron.setVisibility(single ? View.GONE : View.VISIBLE);
      if (mDiscardAction != View.NO_ID) ViewCompat.removeAccessibilityAction(itemView, mDiscardAction);
      mDiscardAction = View.NO_ID;
      if (single) {
        itemView.setOnLongClickListener(v -> {
          mListener.onDiscardDraft();
          return true;
        });
        mDiscardAction = addAction(itemView, resources().getString(R.string.action_discard), mListener::onDiscardDraft);
      } else {
        // Each draft of the list has its own Discard.
        itemView.setOnLongClickListener(null);
        itemView.setLongClickable(false);
      }
    }
  }

  private final class LookBackHolder extends Holder {
    private final TextView mText = itemView.findViewById(R.id.text_home_line);

    LookBackHolder(@NonNull ViewGroup parent) {
      super(parent, R.layout.item_home_line);
      ((ImageView) itemView.findViewById(R.id.image_home_line)).setImageResource(R.drawable.ic_history);
      itemView.findViewById(R.id.button_home_line).setVisibility(View.GONE);
      itemView.setOnClickListener(v -> mListener.onOpenLookBack());
    }

    @Override
    void bind(@NonNull HomeRow row) {
      mText.setText(row.text);
      itemView.setContentDescription(row.description);
    }
  }

  private final class EmptyHolder extends Holder {
    EmptyHolder(@NonNull ViewGroup parent) {
      super(parent, R.layout.item_home_empty);
      itemView.findViewById(R.id.button_home_write_first)
          .setOnClickListener(v -> mListener.onWriteFirstEntry());
      itemView.findViewById(R.id.button_home_import).setOnClickListener(v -> mListener.onImport());
    }

    @Override
    void bind(@NonNull HomeRow row) {
      // Always the same.
    }
  }

  private final class YearHolder extends Holder {
    private final ImageView mChevron = itemView.findViewById(R.id.image_year_chevron);
    private final TextView mTitle = itemView.findViewById(R.id.text_year_title);
    private final TextView mCount = itemView.findViewById(R.id.text_year_count);
    private final View mHeading = itemView.findViewById(R.id.heading_year);
    private final View mNewMonth = itemView.findViewById(R.id.button_new_month);
    private HomeRow mRow;
    private int mStatsAction = View.NO_ID;

    YearHolder(@NonNull ViewGroup parent) {
      super(parent, R.layout.item_home_year);
      ViewCompat.setAccessibilityHeading(mHeading, true);
      mHeading.setOnClickListener(v -> mListener.onToggleYear(mRow.year, !mRow.open));
      mHeading.setOnLongClickListener(v -> {
        mListener.onYearMenu(mTitle, mRow.year);
        return true;
      });
      addAction(mHeading, resources().getString(R.string.action_save_as_text),
          () -> mListener.onExportYear(mRow.year));
      mNewMonth.setOnClickListener(v -> mListener.onNewMonth());
    }

    @Override
    void bind(@NonNull HomeRow row) {
      mRow = row;
      mTitle.setText(String.valueOf(row.year));
      mCount.setText(entryCount(row.count));
      mChevron.setRotation(row.open ? 180 : 0);
      ViewCompat.setStateDescription(mHeading, resources().getString(
          row.open ? R.string.home_year_open : R.string.home_year_closed));
      if (mStatsAction != View.NO_ID) ViewCompat.removeAccessibilityAction(mHeading, mStatsAction);
      mStatsAction = addAction(mHeading, resources().getString(R.string.home_year_stats,
          String.valueOf(row.year)), () -> mListener.onYearStats(mRow.year));
      mNewMonth.setVisibility(row.newest ? View.VISIBLE : View.GONE);
    }
  }

  private final class MonthHolder extends Holder {
    private final TextView mBadge = itemView.findViewById(R.id.text_month_badge);
    private final TextView mTitle = itemView.findViewById(R.id.text_month_title);
    private final TextView mCount = itemView.findViewById(R.id.text_month_count);
    private final View mMore = itemView.findViewById(R.id.button_month_more);
    /** Month currently bound to this holder; read by the listeners at click time. */
    private FolderSummary mMonth;

    MonthHolder(@NonNull ViewGroup parent) {
      super(parent, R.layout.item_month);
      itemView.setOnClickListener(v -> mListener.onOpenMonth(mMonth));
      mMore.setOnClickListener(v -> mListener.onMonthMenu(mMore, mMonth));
      itemView.setOnLongClickListener(v -> {
        mListener.onMonthMenu(mMore, mMonth);
        return true;
      });
    }

    @Override
    void bind(@NonNull HomeRow row) {
      mMonth = row.month;
      DiaryEntry folder = mMonth.folder;
      mBadge.setText(DateLabels.monthBadge(folder.getMonth(), Locale.getDefault()));
      mTitle.setText(DateLabels.monthYear(folder.getMonth(), folder.getYear(), Locale.getDefault()));
      mCount.setText(entryCount(mMonth.entryCount));
    }
  }

  private static int addAction(@NonNull View view, @NonNull String label, @NonNull Runnable action) {
    return ViewCompat.addAccessibilityAction(view, label, (v, args) -> {
      action.run();
      return true;
    });
  }
}
