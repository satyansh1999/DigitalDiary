package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavBackStackEntry;

import java.util.List;
import java.util.UUID;

/**
 * Hands the entries found from Search to the reading screen, which swipes through them. It lives
 * in the back stack entry of Search. The reading screen keeps its own copy in its saved state, so
 * this one doesn't have to survive the process.
 */
public class FoundEntries extends ViewModel {

  @Nullable private List<UUID> mIds;

  static void put(@NonNull NavBackStackEntry search, @NonNull List<UUID> ids) {
    new ViewModelProvider(search).get(FoundEntries.class).mIds = ids;
  }

  /** The entries found when a result was opened, or null if that isn't known any more. */
  @Nullable
  static List<UUID> get(@Nullable NavBackStackEntry search) {
    return search == null ? null : new ViewModelProvider(search).get(FoundEntries.class).mIds;
  }
}
