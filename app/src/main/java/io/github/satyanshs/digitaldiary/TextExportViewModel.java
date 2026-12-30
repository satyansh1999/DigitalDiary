package io.github.satyanshs.digitaldiary;

import android.app.Application;
import android.net.Uri;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Finds the entries for {@link TextExportSheet} and writes the file, off the main thread and also
 * across a rotation.
 */
public class TextExportViewModel extends AndroidViewModel {

  enum Step { LOADING, READY, WRITING, SAVED, FAILED, LOAD_FAILED }

  static final class State {
    @NonNull final Step step;
    /** The entries, oldest first. */
    @NonNull final List<EntryRow> rows;
    /** How many of them are written. */
    final int written;

    private State(@NonNull Step step, @NonNull List<EntryRow> rows, int written) {
      this.step = step;
      this.rows = rows;
      this.written = written;
    }
  }

  /** What the file is called and says besides the entries. */
  static final class Style {
    final boolean pdf;
    /** With a cover and a list of the months; only for a PDF. */
    final boolean cover;
    /** Title of the cover: "My diary", "travel". */
    @NonNull final String title;
    /** {@link ExportPeriod#heading}. */
    @NonNull final String heading;
    @NonNull final ExportPeriod.Range range;

    Style(boolean pdf, boolean cover, @NonNull String title, @NonNull String heading,
          @NonNull ExportPeriod.Range range) {
      this.pdf = pdf;
      this.cover = cover;
      this.title = title;
      this.heading = heading;
      this.range = range;
    }
  }

  private final MutableLiveData<State> mState = new MutableLiveData<>();
  private final ExecutorService mExecutor =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "DigitalDiary-export"));
  /** The diary; null until it is loaded. */
  @Nullable private List<EntryRow> mAll;
  @Nullable private String mQuery;
  @NonNull private SearchFilter mFilter = SearchFilter.NONE;
  /** Counts the calls of {@link #select}, so that an old one doesn't replace a newer one. */
  private final AtomicInteger mSelection = new AtomicInteger();

  public TextExportViewModel(@NonNull Application application) {
    super(application);
  }

  @NonNull
  LiveData<State> getState() {
    return mState;
  }

  boolean isReady() {
    State state = mState.getValue();
    return state != null && state.step == Step.READY && !state.rows.isEmpty();
  }

  /** Loads the diary and finds the entries, the first time only. */
  @MainThread
  void load(@NonNull SearchFilter filter, @Nullable String query) {
    if (mState.getValue() != null) return;
    mFilter = filter;
    mQuery = query;
    mState.setValue(new State(Step.LOADING, Collections.emptyList(), 0));
    DiaryRepository.getInstance().loadRows(new DiaryRepository.ResultCallback<List<EntryRow>>() {
      @Override
      public void onSuccess(List<EntryRow> all) {
        mAll = all;
        select(mFilter);
      }

      @Override
      public void onError(Exception e) {
        mState.setValue(new State(Step.LOAD_FAILED, Collections.emptyList(), 0));
      }
    });
  }

  /** Finds the entries of other dates. */
  @MainThread
  void select(@NonNull SearchFilter filter) {
    mFilter = filter;
    List<EntryRow> all = mAll;
    if (all == null) return; // load() does it
    int selection = mSelection.incrementAndGet();
    mState.setValue(new State(Step.LOADING, Collections.emptyList(), 0));
    // Not on the main thread, because of the tags and the search text.
    mExecutor.execute(() -> {
      List<EntryRow> found = ExportText.select(all, mQuery, filter);
      if (selection == mSelection.get()) mState.postValue(new State(Step.READY, found, 0));
    });
  }

  /** Writes the entries to a new file, which is deleted again if that fails. */
  @MainThread
  void write(@NonNull Uri uri, @NonNull Style style) {
    State state = mState.getValue();
    if (state == null || !isReady()) return;
    List<EntryRow> rows = state.rows;
    mState.setValue(new State(Step.WRITING, rows, 0));
    BackupTarget file = new UriFile(getApplication(), uri);
    mExecutor.execute(() -> {
      Step end = Step.SAVED;
      try (OutputStream out = new BufferedOutputStream(file.openOutput())) {
        write(out, style, rows);
        out.flush();
      } catch (Exception | OutOfMemoryError e) {
        end = Step.FAILED;
      }
      if (end == Step.FAILED) file.delete();
      mState.postValue(new State(end, rows, rows.size()));
    });
  }

  @WorkerThread
  private void write(@NonNull OutputStream out, @NonNull Style style, @NonNull List<EntryRow> rows)
      throws IOException {
    Application app = getApplication();
    Locale locale = Locale.getDefault();
    ExportText.Words words = new Words(app);
    ExportText.Heading heading = new ExportText.Heading(style.heading, Arrays.asList(
        words.entries(rows.size()),
        app.getString(R.string.export_saved_on, date(Days.today(), locale))));
    ExportText.Progress progress =
        written -> mState.postValue(new State(Step.WRITING, rows, written));
    if (style.pdf) {
      int[] colours = new int[DiaryEntry.MOOD_MAX];
      for (int i = 0; i < colours.length; i++) {
        colours[i] = MoodColours.of(app, DiaryEntry.MOOD_MIN + i);
      }
      String from = date(style.range.from, locale), to = date(style.range.to, locale);
      ExportPdf.Cover cover = !style.cover ? null : new ExportPdf.Cover(style.title,
          from.equals(to) ? from : app.getString(R.string.search_dates_between, from, to));
      ExportPdf.write(out, heading, cover, rows, words, colours, locale, progress);
    } else {
      Writer writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
      ExportText.write(writer, heading, rows, words, locale, progress);
      writer.flush();
    }
  }

  @NonNull
  private static String date(int date, @NonNull Locale locale) {
    return ExportText.date(Days.year(date), Days.month(date), Days.day(date), locale);
  }

  /** The app's texts for the file. */
  private static final class Words implements ExportText.Words {
    private final Application mApp;

    Words(@NonNull Application app) {
      mApp = app;
    }

    @NonNull
    @Override
    public String mood(int mood) {
      return mApp.getString(R.string.export_mood, moodName(mood));
    }

    @NonNull
    @Override
    public String favourite() {
      return mApp.getString(R.string.export_favourite);
    }

    @NonNull
    @Override
    public String tags(@NonNull String tags) {
      return mApp.getString(R.string.export_tags, tags);
    }

    @NonNull
    @Override
    public String moodName(int mood) {
      return mApp.getString(MoodPicker.labelFor(mood));
    }

    @NonNull
    @Override
    public String favouriteInLine(boolean first) {
      return mApp.getString(first ? R.string.export_favourite_first : R.string.export_favourite_later);
    }

    @NonNull
    @Override
    public String entries(int count) {
      return mApp.getResources().getQuantityString(R.plurals.entry_count, count, count);
    }

    @NonNull
    @Override
    public String page(int page, int pages) {
      return mApp.getString(R.string.export_page, page, pages);
    }

    @NonNull
    @Override
    public String contents() {
      return mApp.getString(R.string.export_contents);
    }
  }

  @Override
  protected void onCleared() {
    mExecutor.shutdown(); // a file that is being written is still finished
  }
}
