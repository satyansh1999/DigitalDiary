package io.github.satyanshs.digitaldiary;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;

import java.util.Calendar;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * State of the statistics screen ({@link StatsFragment}) and its sheets: the period, the chosen
 * bars and the scroll position (saved state, so they survive rotation and process death; opening
 * Search and coming back keeps this object), and the figures, computed on a thread of its own.
 */
public class StatsViewModel extends AndroidViewModel {
  /** Nav argument: a year to open on, or 0. */
  private static final String ARG_YEAR = "year";
  // Not the names of nav arguments, which are in the same handle.
  private static final String KEY_KIND = "stats_kind";
  private static final String KEY_FROM = "stats_from";
  private static final String KEY_TO = "stats_to";
  private static final String KEY_CHOSEN = "stats_chosen_";
  private static final String KEY_SCROLL_CARD = "stats_scroll_card";
  private static final String KEY_SCROLL_OFFSET = "stats_scroll_offset";

  private final SavedStateHandle mState;
  private final StatsPrefs mPrefs;
  private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
  /** Number of the newest computation; the results of older ones are dropped. */
  private final AtomicInteger mNewest = new AtomicInteger();
  private final MutableLiveData<StatsPeriod> mPeriod = new MutableLiveData<>();
  private final MediatorLiveData<DiaryStats> mStats = new MediatorLiveData<>();
  private final MutableLiveData<DiaryStats> mComputed = new MutableLiveData<>();
  private final MutableLiveData<StatsLayout> mLayout = new MutableLiveData<>();
  private final MutableLiveData<Set<String>> mHiddenWords = new MutableLiveData<>();
  @Nullable private List<EntryRow> mRows;
  /** The words of {@link #mIndexedRows}; only used on the executor's thread. */
  private WordIndex mIndex;
  private List<EntryRow> mIndexedRows;

  public StatsViewModel(@NonNull Application app, @NonNull SavedStateHandle state) {
    super(app);
    mState = state;
    mPrefs = new StatsPrefs(app);
    mLayout.setValue(mPrefs.layout());
    mHiddenWords.setValue(mPrefs.hiddenWords());
    mPeriod.setValue(firstPeriod());
    mStats.addSource(DiaryRepository.getInstance().getRows(), rows -> {
      mRows = rows;
      compute();
    });
    mStats.addSource(mComputed, stats -> {
      if (stats.period.equals(period())) mStats.setValue(stats); // else it came too late
    });
  }

  private static int firstDayOfWeek() {
    return Calendar.getInstance().getFirstDayOfWeek();
  }

  /** The saved period, else the year of the argument, else the present one of the last kind. */
  @NonNull
  private StatsPeriod firstPeriod() {
    int today = Days.today();
    Integer from = mState.get(KEY_FROM), to = mState.get(KEY_TO);
    if (from != null && to != null) {
      return period(StatsPrefs.kindOf(mState.get(KEY_KIND)), from, to, today);
    }
    Integer year = mState.get(ARG_YEAR);
    if (year != null && year > 0) {
      return StatsPeriod.of(StatsPeriod.Kind.YEAR, Days.monthStart(year, 0), today, firstDayOfWeek());
    }
    return period(mPrefs.kind(), mPrefs.kind() == StatsPeriod.Kind.OWN ? mPrefs.ownFrom() : 0,
        mPrefs.ownTo(), today);
  }

  @NonNull
  private static StatsPeriod period(@NonNull StatsPeriod.Kind kind, int from, int to, int today) {
    if (kind != StatsPeriod.Kind.OWN) return StatsPeriod.of(kind, from, today, firstDayOfWeek());
    if (from <= 0 || to <= 0) {
      return StatsPeriod.of(StatsPeriod.Kind.YEAR, today, today, firstDayOfWeek());
    }
    return StatsPeriod.own(from, to, today, firstDayOfWeek());
  }

  // --- Period ------------------------------------------------------------------------------------

  @NonNull
  public LiveData<StatsPeriod> getPeriod() {
    return mPeriod;
  }

  @NonNull
  StatsPeriod period() {
    StatsPeriod period = mPeriod.getValue();
    if (period == null) throw new IllegalStateException(); // set in the constructor
    return period;
  }

  /** The user chose a kind other than own dates: its present period. */
  void chooseKind(@NonNull StatsPeriod.Kind kind) {
    if (kind == period().kind) return;
    show(StatsPeriod.of(kind, 0, Days.today(), firstDayOfWeek()));
    mPrefs.savePeriod(period());
  }

  void chooseOwnDates(int from, int to) {
    show(StatsPeriod.own(from, to, Days.today(), firstDayOfWeek()));
    mPrefs.savePeriod(period());
  }

  void step(int delta) {
    StatsPeriod next = period().step(delta);
    if (!next.equals(period())) show(next);
  }

  /** Call when the screen appears: another day may have begun, or the week start changed. */
  void refreshToday() {
    StatsPeriod now = period(period().kind, period().from, period().end, Days.today());
    if (!now.equals(period())) show(now);
  }

  private void show(@NonNull StatsPeriod period) {
    mState.set(KEY_KIND, period.kind.name());
    mState.set(KEY_FROM, period.from);
    mState.set(KEY_TO, period.end);
    for (StatsLayout.Card card : StatsLayout.Card.values()) choose(card, null);
    mPeriod.setValue(period);
    compute();
  }

  // --- Figures -----------------------------------------------------------------------------------

  /** The figures of {@link #getPeriod}, a moment after it changes. */
  @NonNull
  public LiveData<DiaryStats> getStats() {
    return mStats;
  }

  private void compute() {
    List<EntryRow> rows = mRows;
    if (rows == null) return;
    StatsPeriod period = period();
    Set<String> hidden = hiddenWords();
    int number = mNewest.incrementAndGet();
    mExecutor.execute(() -> {
      if (number != mNewest.get()) return;
      if (rows != mIndexedRows) {
        mIndex = new WordIndex(rows);
        mIndexedRows = rows;
      }
      DiaryStats stats = DiaryStats.compute(rows, mIndex, period, firstDayOfWeek(), hidden);
      if (number == mNewest.get()) mComputed.postValue(stats);
    });
  }

  @Override
  protected void onCleared() {
    mNewest.incrementAndGet();
    mExecutor.shutdownNow();
  }

  // --- Chosen bars and scroll position -------------------------------------------------------------

  /** Remembers what is chosen in the chart of {@code card}; null = nothing. */
  void choose(@NonNull StatsLayout.Card card, @Nullable String choice) {
    mState.set(KEY_CHOSEN + card.key, choice);
  }

  @Nullable
  String chosen(@NonNull StatsLayout.Card card) {
    return mState.get(KEY_CHOSEN + card.key);
  }

  /** The bar chosen in the chart of {@code card}, or -1. */
  int chosenBar(@NonNull StatsLayout.Card card) {
    String chosen = chosen(card);
    try {
      return chosen == null ? -1 : Integer.parseInt(chosen);
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  /** @param card the first card in sight, @param offset how much of it is above the edge, in px */
  void saveScroll(@NonNull StatsLayout.Card card, int offset) {
    mState.set(KEY_SCROLL_CARD, card.name());
    mState.set(KEY_SCROLL_OFFSET, offset);
  }

  @Nullable
  StatsLayout.Card scrollCard() {
    String name = mState.get(KEY_SCROLL_CARD);
    for (StatsLayout.Card card : StatsLayout.Card.values()) if (card.name().equals(name)) return card;
    return null;
  }

  int scrollOffset() {
    Integer offset = mState.get(KEY_SCROLL_OFFSET);
    return offset == null ? 0 : offset;
  }

  // --- Cards and hidden words ----------------------------------------------------------------------

  @NonNull
  public LiveData<StatsLayout> getLayout() {
    return mLayout;
  }

  void setLayout(@NonNull StatsLayout layout) {
    mPrefs.saveLayout(layout);
    mLayout.setValue(layout);
  }

  @NonNull
  public LiveData<Set<String>> getHiddenWords() {
    return mHiddenWords;
  }

  @NonNull
  private Set<String> hiddenWords() {
    return mPrefs.hiddenWords();
  }

  void setWordHidden(@NonNull String word, boolean hidden) {
    Set<String> words = hiddenWords();
    if (hidden ? !words.add(word) : !words.remove(word)) return;
    mPrefs.saveHiddenWords(words);
    mHiddenWords.setValue(words);
    compute();
  }
}
