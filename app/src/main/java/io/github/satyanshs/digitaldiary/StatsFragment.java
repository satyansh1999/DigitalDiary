package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Pair;
import androidx.core.view.MenuProvider;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.snackbar.Snackbar;

import java.util.Set;

/**
 * Statistics screen (nav destination {@code statsFragment}). On top the period: week, month, year,
 * all or own dates, with arrows; below it the cards ({@link StatsCards}), which scroll. The
 * toolbar icon opens {@link StatsCardsSheet} to hide and order them. Tiles, words, tags, moods and
 * bars open Search with the period and themselves as filter.
 *
 * <p>The figures come from {@link DiaryStats} by way of {@link StatsViewModel}, which also keeps
 * the state. The nav argument {@code year} opens the screen on that year.
 */
public class StatsFragment extends Fragment implements StatsCards.Listener {

  private static final String TAG_DATE_PICKER = "stats_date_picker";

  private static final int[] CHIPS = {R.id.chip_stats_week, R.id.chip_stats_month,
      R.id.chip_stats_year, R.id.chip_stats_all, R.id.chip_stats_own};
  private static final StatsPeriod.Kind[] KINDS = {StatsPeriod.Kind.WEEK, StatsPeriod.Kind.MONTH,
      StatsPeriod.Kind.YEAR, StatsPeriod.Kind.ALL, StatsPeriod.Kind.OWN};

  private StatsViewModel mViewModel;
  private StatsCards mCards;
  /** The scroll position of before is shown again, once there are cards. */
  private boolean mScrollRestored;

  public StatsFragment() {
    super(R.layout.fragment_stats);
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    // The date picker's window has to be secure before it is shown for the first time, also when
    // it is restored. MaterialDatePicker is final, but has its dialog once its view exists.
    getChildFragmentManager().registerFragmentLifecycleCallbacks(
        new FragmentManager.FragmentLifecycleCallbacks() {
          @Override
          public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                            @NonNull View v, @Nullable Bundle state) {
            if (f instanceof DialogFragment) SecureWindows.apply(((DialogFragment) f).getDialog());
          }
        }, false);
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(StatsViewModel.class);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mScrollRestored = false;
    mCards = new StatsCards(view.<LinearLayout>findViewById(R.id.cards_stats), mViewModel, this);
    for (int i = 0; i < CHIPS.length; i++) {
      StatsPeriod.Kind kind = KINDS[i];
      view.findViewById(CHIPS[i]).setOnClickListener(v -> {
        if (kind == StatsPeriod.Kind.OWN) pickDates();
        else mViewModel.chooseKind(kind);
        showPeriod(); // the tapped chip counts only once its dates are chosen
      });
    }
    view.findViewById(R.id.button_stats_previous).setOnClickListener(v -> mViewModel.step(-1));
    view.findViewById(R.id.button_stats_next).setOnClickListener(v -> mViewModel.step(+1));

    MaterialDatePicker<?> picker =
        (MaterialDatePicker<?>) getChildFragmentManager().findFragmentByTag(TAG_DATE_PICKER);
    if (picker != null) listen(picker);

    mViewModel.getPeriod().observe(getViewLifecycleOwner(), period -> showPeriod());
    mViewModel.getStats().observe(getViewLifecycleOwner(), stats -> showStats());
    mViewModel.getLayout().observe(getViewLifecycleOwner(), layout -> showStats());
    mViewModel.getHiddenWords().observe(getViewLifecycleOwner(), words -> showStats());

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        inflater.inflate(R.menu.menu_stats, menu);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() != R.id.action_stats_cards) return false;
        show(new StatsCardsSheet(), "stats_cards");
        return true;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
  }

  @Override
  public void onStart() {
    super.onStart();
    mViewModel.refreshToday();
  }

  @Override
  public void onPause() {
    super.onPause();
    saveScroll();
  }

  @Override
  public void onDestroyView() {
    super.onDestroyView();
    mCards = null;
  }

  private void show(@NonNull DialogFragment dialog, @NonNull String tag) {
    FragmentManager fm = getChildFragmentManager();
    if (!fm.isStateSaved() && fm.findFragmentByTag(tag) == null) dialog.show(fm, tag);
  }

  // --- Period ------------------------------------------------------------------------------------

  private void showPeriod() {
    View view = requireView();
    StatsPeriod period = mViewModel.period();
    ChipGroup chips = view.findViewById(R.id.chips_stats_period);
    for (int i = 0; i < CHIPS.length; i++) if (KINDS[i] == period.kind) chips.check(CHIPS[i]);
    DiaryStats stats = mViewModel.getStats().getValue();
    String label = new StatsLabels(getResources()).period(period,
        stats == null || stats.period.kind != StatsPeriod.Kind.ALL ? 0 : stats.from);
    TextView heading = view.findViewById(R.id.text_stats_period);
    if (!label.contentEquals(heading.getText())) heading.setText(label); // TalkBack reads it
    View previous = view.findViewById(R.id.button_stats_previous);
    View next = view.findViewById(R.id.button_stats_next);
    previous.setVisibility(period.hasSteps() ? View.VISIBLE : View.INVISIBLE);
    next.setVisibility(period.hasSteps() ? View.VISIBLE : View.INVISIBLE);
    previous.setEnabled(period.hasPrevious());
    next.setEnabled(period.hasNext());
  }

  /** Asks for the first and last day; none after today. */
  private void pickDates() {
    FragmentManager fm = getChildFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG_DATE_PICKER) != null) return;
    MaterialDatePicker.Builder<Pair<Long, Long>> builder = MaterialDatePicker.Builder.dateRangePicker()
        .setTitleText(R.string.stats_own_dates_title)
        .setCalendarConstraints(new CalendarConstraints.Builder()
            .setEnd(utcMillis(Days.today()))
            .setValidator(DateValidatorPointBackward.now())
            .build());
    StatsPeriod period = mViewModel.period();
    if (period.kind == StatsPeriod.Kind.OWN) {
      builder.setSelection(new Pair<>(utcMillis(period.from), utcMillis(period.to)));
    }
    MaterialDatePicker<Pair<Long, Long>> picker = builder.build();
    listen(picker);
    picker.show(fm, TAG_DATE_PICKER);
  }

  private static long utcMillis(int date) {
    return DateLabels.toUtcMillis(Days.year(date), Days.month(date), Days.day(date));
  }

  private void listen(@NonNull MaterialDatePicker<?> picker) {
    picker.addOnPositiveButtonClickListener(selection -> {
      if (!(selection instanceof Pair)) return;
      Object from = ((Pair<?, ?>) selection).first, to = ((Pair<?, ?>) selection).second;
      if (from instanceof Long && to instanceof Long) {
        mViewModel.chooseOwnDates(number((Long) from), number((Long) to));
      }
    });
  }

  private static int number(long utcMillis) {
    int[] date = DateLabels.fromUtcMillis(utcMillis);
    return Days.number(date[0], date[1], date[2]);
  }

  // --- Cards -------------------------------------------------------------------------------------

  private void showStats() {
    View view = requireView();
    DiaryStats stats = mViewModel.getStats().getValue();
    StatsLayout layout = mViewModel.getLayout().getValue();
    Set<String> hidden = mViewModel.getHiddenWords().getValue();
    if (stats == null || layout == null || hidden == null) return; // the figures are on their way
    boolean empty = stats.entriesInAll == 0;
    view.findViewById(R.id.content_stats).setVisibility(empty ? View.GONE : View.VISIBLE);
    view.findViewById(R.id.empty_stats).setVisibility(empty ? View.VISIBLE : View.GONE);
    if (empty) return;
    if (stats.period.kind == StatsPeriod.Kind.ALL) showPeriod(); // "Since …" is known only now
    mCards.show(stats, layout, hidden.size());
    if (!mScrollRestored) {
      mScrollRestored = true;
      restoreScroll();
    }
  }

  /** Remembers the first card in sight, because the height of the cards depends on the width. */
  private void saveScroll() {
    if (!mScrollRestored || getView() == null) return;
    int top = requireView().findViewById(R.id.scroll_stats).getScrollY();
    LinearLayout cards = requireView().findViewById(R.id.cards_stats);
    for (int i = 0; i < cards.getChildCount(); i++) {
      View child = cards.getChildAt(i);
      if (child.getVisibility() == View.GONE || child.getBottom() <= top) continue;
      for (StatsLayout.Card card : StatsLayout.Card.values()) {
        if (card.view == child.getId()) {
          mViewModel.saveScroll(card, top - child.getTop());
          return;
        }
      }
    }
  }

  private void restoreScroll() {
    StatsLayout.Card card = mViewModel.scrollCard();
    if (card == null) return;
    NestedScrollView scroll = requireView().findViewById(R.id.scroll_stats);
    View view = scroll.findViewById(card.view);
    if (view.getVisibility() == View.GONE) return;
    // The cards have no place before they are laid out.
    OneShotPreDrawListener.add(scroll, () ->
        scroll.scrollTo(0, view.getTop() + mViewModel.scrollOffset()));
  }

  @Override
  public void onOpenEntries(@NonNull SearchFilter filter) {
    StatsFragmentDirections.OpenSearchAction action = StatsFragmentDirections.openSearchAction();
    action.setFilter(filter.encode());
    NavHelper.navigate(this, action);
  }

  @Override
  public void onOpenSilence(@NonNull DiaryStats stats) {
    show(StatsSilenceSheet.newInstance(stats), "stats_silence");
  }

  @Override
  public void onHideWord(@NonNull String word) {
    mViewModel.setWordHidden(word, true);
    NavHelper.snackbar(this, requireView(), getString(R.string.stats_word_hidden), Snackbar.LENGTH_LONG)
        .setAction(R.string.action_undo, v -> mViewModel.setWordHidden(word, false))
        .show();
  }

  @Override
  public void onShowHiddenWords() {
    show(StatsListSheet.hiddenWords(), "stats_hidden_words");
  }

  @Override
  public void onShowAllTags() {
    show(StatsListSheet.allTags(), "stats_all_tags");
  }
}
