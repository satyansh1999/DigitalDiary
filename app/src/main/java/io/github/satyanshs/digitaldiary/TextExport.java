package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

/** "Save as PDF or text…": writes the entries of a period, a tag or a search to a readable file. */
final class TextExport {
  private static final String TAG = "textExport";

  private TextExport() {}

  /**
   * Asks for the format (with the number of entries and the warning that the file isn't
   * encrypted), then for a place, and writes the entries oldest first ({@link TextExportSheet}).
   *
   * @param filter which entries, for example {@code SearchFilter.NONE.withYear(2025)}
   * @param query  search text that narrows them further, or null; with neither: the whole diary
   * @param name   what they are, for the title and the file name: "March 2026", "2025", "travel"
   */
  static void start(@NonNull Fragment from, @NonNull SearchFilter filter, @Nullable String query,
                    @NonNull String name) {
    // The activity's: the sheet outlives the screen, for example while the file is written.
    FragmentManager fm = from.requireActivity().getSupportFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) return;
    TextExportSheet.create(filter, query, name).show(fm, TAG);
  }
}
