package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import java.util.HashSet;
import java.util.Set;

/**
 * What the statistics screen remembers on the phone: the kind of period last chosen (with the
 * dates, if they were the user's own), the cards and their order, and the hidden words.
 */
final class StatsPrefs {

  private static final String KEY_KIND = "stats_period_kind";
  private static final String KEY_OWN_FROM = "stats_own_from";
  private static final String KEY_OWN_TO = "stats_own_to";
  private static final String KEY_CARDS = "stats_cards";
  private static final String KEY_HIDDEN_WORDS = "stats_hidden_words";

  private final SharedPreferences mPrefs;

  StatsPrefs(@NonNull Context context) {
    mPrefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
  }

  /** The kind that was chosen last; Year at first. */
  @NonNull
  StatsPeriod.Kind kind() {
    return kindOf(mPrefs.getString(KEY_KIND, null));
  }

  @NonNull
  static StatsPeriod.Kind kindOf(@Nullable String name) {
    for (StatsPeriod.Kind kind : StatsPeriod.Kind.values()) {
      if (kind.name().equals(name)) return kind;
    }
    return StatsPeriod.Kind.YEAR;
  }

  /** The own dates that were chosen last ({@link Days#number}); 0 if there are none. */
  int ownFrom() {
    return mPrefs.getInt(KEY_OWN_FROM, 0);
  }

  int ownTo() {
    return mPrefs.getInt(KEY_OWN_TO, 0);
  }

  void savePeriod(@NonNull StatsPeriod period) {
    SharedPreferences.Editor editor = mPrefs.edit().putString(KEY_KIND, period.kind.name());
    if (period.kind == StatsPeriod.Kind.OWN) {
      editor.putInt(KEY_OWN_FROM, period.from).putInt(KEY_OWN_TO, period.to);
    }
    editor.apply();
  }

  @NonNull
  StatsLayout layout() {
    return StatsLayout.read(mPrefs.getString(KEY_CARDS, null));
  }

  void saveLayout(@NonNull StatsLayout layout) {
    mPrefs.edit().putString(KEY_CARDS, layout.write()).apply();
  }

  /** Folded words ({@link TextFold}); a copy. */
  @NonNull
  Set<String> hiddenWords() {
    return new HashSet<>(mPrefs.getStringSet(KEY_HIDDEN_WORDS, new HashSet<>()));
  }

  void saveHiddenWords(@NonNull Set<String> words) {
    mPrefs.edit().putStringSet(KEY_HIDDEN_WORDS, new HashSet<>(words)).apply();
  }

  /** Forgets what comes from the diary's text, when all data is deleted. The cards stay. */
  void clearHiddenWords() {
    mPrefs.edit().remove(KEY_HIDDEN_WORDS).apply();
  }
}
