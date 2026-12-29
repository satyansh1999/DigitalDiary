package io.github.satyanshs.digitaldiary;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which cards the statistics screen shows, and in which order. Immutable; the methods that change
 * something return a copy. A hidden card keeps its place in the order.
 */
public final class StatsLayout {

  /** The cards in their first order. */
  public enum Card {
    TOTALS("totals", R.string.stats_card_totals, R.id.grid_stat_tiles),
    YEARS("years", R.string.stats_card_years, R.id.card_stats_years),
    LENGTH("length", R.string.stats_card_length, R.id.card_stats_length),
    MOODS("moods", R.string.stats_moods, R.id.card_stats_moods),
    WEEKDAYS("weekdays", R.string.stats_most_active, R.id.card_stats_weekdays),
    WORDS("words", R.string.stats_card_words, R.id.card_stats_words),
    TAGS("tags", R.string.stats_card_tags, R.id.card_stats_tags);

    /** The name in the settings; never change it. */
    @NonNull final String key;
    @StringRes final int name;
    @IdRes final int view;

    Card(@NonNull String key, @StringRes int name, @IdRes int view) {
      this.key = key;
      this.name = name;
      this.view = view;
    }

    @Nullable
    private static Card of(@NonNull String key) {
      for (Card card : values()) if (card.key.equals(key)) return card;
      return null;
    }
  }

  private static final String HIDDEN = "-";

  /** Every card in the user's order, and whether it is shown. */
  @NonNull private final Map<Card, Boolean> mCards;

  private StatsLayout(@NonNull Map<Card, Boolean> cards) {
    mCards = cards;
  }

  /** Every card, also the hidden ones, in the user's order. */
  @NonNull
  public List<Card> order() {
    return Collections.unmodifiableList(new ArrayList<>(mCards.keySet()));
  }

  public boolean isShown(@NonNull Card card) {
    return Boolean.TRUE.equals(mCards.get(card));
  }

  public boolean isEverythingHidden() {
    return !mCards.containsValue(true);
  }

  @NonNull
  public StatsLayout withShown(@NonNull Card card, boolean shown) {
    Map<Card, Boolean> cards = new LinkedHashMap<>(mCards);
    cards.put(card, shown);
    return new StatsLayout(cards);
  }

  /** Moves the card at place {@code from} of {@link #order} to place {@code to}. */
  @NonNull
  public StatsLayout move(int from, int to) {
    List<Card> order = new ArrayList<>(mCards.keySet());
    order.add(to, order.remove(from));
    Map<Card, Boolean> cards = new LinkedHashMap<>();
    for (Card card : order) cards.put(card, mCards.get(card));
    return new StatsLayout(cards);
  }

  /** The text for the settings: the keys in order, hidden ones with a minus. */
  @NonNull
  public String write() {
    StringBuilder out = new StringBuilder();
    for (Map.Entry<Card, Boolean> card : mCards.entrySet()) {
      if (out.length() > 0) out.append(',');
      out.append(card.getValue() ? "" : HIDDEN).append(card.getKey().key);
    }
    return out.toString();
  }

  /**
   * Reads {@link #write}. Never fails: unknown cards are left out, and cards that are not in the
   * text (new in a later version, or no text at all) are shown at the end.
   */
  @NonNull
  public static StatsLayout read(@Nullable String text) {
    Map<Card, Boolean> cards = new LinkedHashMap<>();
    for (String part : (text == null ? "" : text).split(",")) {
      boolean hidden = part.startsWith(HIDDEN);
      Card card = Card.of(hidden ? part.substring(HIDDEN.length()) : part);
      if (card != null && !cards.containsKey(card)) cards.put(card, !hidden);
    }
    for (Card card : Card.values()) if (!cards.containsKey(card)) cards.put(card, true);
    return new StatsLayout(cards);
  }
}
