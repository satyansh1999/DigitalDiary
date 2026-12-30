package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the home screen remembers across restarts: which years were opened or closed, and the ids
 * (nothing else) of the random entries shown last.
 */
final class HomePrefs {
  private static final String YEAR_OPEN = "home_year_open_";
  private static final String RECENT_RANDOM = "home_recent_random";

  private final SharedPreferences mPrefs;

  HomePrefs(@NonNull Context context) {
    mPrefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
  }

  /** The years the user toggled, with true for open. */
  @NonNull
  Map<Integer, Boolean> toggledYears() {
    Map<Integer, Boolean> years = new HashMap<>();
    for (Map.Entry<String, ?> entry : mPrefs.getAll().entrySet()) {
      if (!entry.getKey().startsWith(YEAR_OPEN) || !(entry.getValue() instanceof Boolean)) continue;
      try {
        years.put(Integer.valueOf(entry.getKey().substring(YEAR_OPEN.length())),
            (Boolean) entry.getValue());
      } catch (NumberFormatException ignored) {
        // Not one of ours.
      }
    }
    return years;
  }

  void setYearOpen(int year, boolean open) {
    mPrefs.edit().putBoolean(YEAR_OPEN + year, open).apply();
  }

  /** The random entries shown last, oldest first ({@link LookBack#random}). */
  @NonNull
  List<UUID> recentRandom() {
    List<UUID> ids = new ArrayList<>();
    for (String id : mPrefs.getString(RECENT_RANDOM, "").split(",")) {
      try {
        ids.add(UUID.fromString(id));
      } catch (IllegalArgumentException ignored) {
        // Nothing stored yet.
      }
    }
    return ids;
  }

  void setRecentRandom(@NonNull List<UUID> ids) {
    StringBuilder text = new StringBuilder();
    for (UUID id : ids) text.append(text.length() == 0 ? "" : ",").append(id);
    mPrefs.edit().putString(RECENT_RANDOM, text.toString()).apply();
  }

  /** Forgets everything, when all data is deleted. */
  void clear() {
    SharedPreferences.Editor edit = mPrefs.edit().remove(RECENT_RANDOM);
    for (String key : mPrefs.getAll().keySet()) if (key.startsWith(YEAR_OPEN)) edit.remove(key);
    edit.apply();
  }
}
