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

/**
 * Finds the entries for {@link TextExportSheet} and writes the file, off the main thread and also
 * across a rotation.
 */
public class TextExportViewModel extends AndroidViewModel {

  enum Step { LOADING, READY, WRITING, SAVED, FAILED, LOAD_FAILED }

  static final class State {
    @NonNull final Step step;
    /** The number of entries. */
    final int count;
    /** How many of them are written. */
    final int written;

    private State(@NonNull Step step, int count, int written) {
      this.step = step;
      this.count = count;
      this.written = written;
    }
  }

  private final MutableLiveData<State> mState = new MutableLiveData<>();
  private final ExecutorService mExecutor =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "DigitalDiary-export"));
  @NonNull private List<EntryRow> mRows = Collections.emptyList();

  public TextExportViewModel(@NonNull Application application) {
    super(application);
  }

  @NonNull
  LiveData<State> getState() {
    return mState;
  }

  boolean isReady() {
    State state = mState.getValue();
    return state != null && state.step == Step.READY && state.count > 0;
  }

  /** Finds the entries, the first time only. */
  @MainThread
  void load(@NonNull SearchFilter filter, @Nullable String query) {
    if (mState.getValue() != null) return;
    mState.setValue(new State(Step.LOADING, 0, 0));
    DiaryRepository.getInstance().loadRows(new DiaryRepository.ResultCallback<List<EntryRow>>() {
      @Override
      public void onSuccess(List<EntryRow> all) {
        // Not on the main thread, because of the tags and the search text.
        mExecutor.execute(() -> {
          List<EntryRow> found = ExportText.select(all, query, filter);
          mRows = found;
          mState.postValue(new State(Step.READY, found.size(), 0));
        });
      }

      @Override
      public void onError(Exception e) {
        mState.setValue(new State(Step.LOAD_FAILED, 0, 0));
      }
    });
  }

  /** Writes the entries to a new file, which is deleted again if that fails. */
  @MainThread
  void write(@NonNull Uri uri, @NonNull String name, boolean pdf) {
    if (!isReady()) return;
    int count = mRows.size();
    mState.setValue(new State(Step.WRITING, count, 0));
    BackupTarget file = new UriFile(getApplication(), uri);
    mExecutor.execute(() -> {
      Step end = Step.SAVED;
      try (OutputStream out = new BufferedOutputStream(file.openOutput())) {
        write(out, name, pdf, count);
        out.flush();
      } catch (Exception | OutOfMemoryError e) {
        end = Step.FAILED;
      }
      if (end == Step.FAILED) file.delete();
      mState.postValue(new State(end, count, count));
    });
  }

  @WorkerThread
  private void write(@NonNull OutputStream out, @NonNull String name, boolean pdf, int count)
      throws IOException {
    Application app = getApplication();
    Locale locale = Locale.getDefault();
    int today = Days.today();
    ExportText.Heading heading = new ExportText.Heading(name, Arrays.asList(
        app.getResources().getQuantityString(R.plurals.entry_count, count, count),
        app.getString(R.string.export_saved_on,
            ExportText.date(Days.year(today), Days.month(today), Days.day(today), locale))));
    ExportText.Words words = new ExportText.Words() {
      @NonNull
      @Override
      public String mood(int mood) {
        return app.getString(R.string.export_mood, app.getString(MoodPicker.labelFor(mood)));
      }

      @NonNull
      @Override
      public String favourite() {
        return app.getString(R.string.export_favourite);
      }

      @NonNull
      @Override
      public String tags(@NonNull String tags) {
        return app.getString(R.string.export_tags, tags);
      }
    };
    ExportText.Progress progress =
        written -> mState.postValue(new State(Step.WRITING, count, written));
    if (pdf) {
      ExportPdf.write(out, heading, mRows, words, locale, progress);
    } else {
      Writer writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
      ExportText.write(writer, heading, mRows, words, locale, progress);
      writer.flush();
    }
  }

  @Override
  protected void onCleared() {
    mExecutor.shutdown(); // a file that is being written is still finished
  }
}
