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
   * Asks for the dates and the format (with the number of entries and the warning that the file
   * isn't encrypted), then for a place, and writes the entries oldest first
   * ({@link TextExportSheet}).
   *
   * @param filter which entries, for example {@code SearchFilter.NONE.withYear(2025)}; its dates
   *               are filled in and can be changed
   * @param query  search text that narrows them further, or null; with neither: the whole diary
   */
  static void start(@NonNull Fragment from, @NonNull SearchFilter filter, @Nullable String query) {
    show(from, TextExportSheet.create(filter, query, 0));
  }

  /** The same for a month: everything in its list, unless other dates are chosen. */
  static void startMonth(@NonNull Fragment from, @NonNull DiaryEntry folder) {
    show(from, TextExportSheet.create(SearchFilter.NONE.withFolder(folder.getId()), null,
        Days.monthStart(folder.getYear(), folder.getMonth())));
  }

  private static void show(@NonNull Fragment from, @NonNull TextExportSheet sheet) {
    // The activity's: the sheet outlives the screen, for example while the file is written.
    FragmentManager fm = from.requireActivity().getSupportFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) return;
    sheet.show(fm, TAG);
  }
}
