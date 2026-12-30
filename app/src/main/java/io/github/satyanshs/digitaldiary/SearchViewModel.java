package io.github.satyanshs.digitaldiary;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * State of the search screen ({@link SearchFragment}) and its sheets: the query and the filter,
 * kept in the {@link SavedStateHandle} so they survive rotation and process death, and what
 * {@link EntrySearch} finds for them in the whole diary. The search runs off the main thread.
 */
public class SearchViewModel extends ViewModel {
  // Keys must differ from the screen's nav arguments, which the SavedStateHandle also holds.
  private static final String KEY_QUERY = "search_query";
  private static final String KEY_FILTER = "search_filter";
  private static final String KEY_INITIALISED = "search_initialised";

  /** What is being searched for. */
  public static final class Request {
    @NonNull public final String query;
    @NonNull public final SearchFilter filter;

    Request(@NonNull String query, @NonNull SearchFilter filter) {
      this.query = query;
      this.filter = filter;
    }

    /** @return true for a blank query without filters, which finds the latest entries */
    public boolean isIdle() {
      return query.trim().isEmpty() && filter.isEmpty();
    }
  }

  /** Entries found for a {@link Request}, latest first. */
  public static final class Results {
    @NonNull public final Request request;
    @NonNull public final List<EntryRow> rows;

    Results(@NonNull Request request, @NonNull List<EntryRow> rows) {
      this.request = request;
      this.rows = rows;
    }
  }

  /** What the diary has to filter by. */
  public static final class Choices {
    /** The most recently used first. */
    @NonNull public final List<TagUse> tags;
    /** Years with entries, newest first. */
    @NonNull public final List<Integer> years;

    Choices(@NonNull List<TagUse> tags, @NonNull List<Integer> years) {
      this.tags = tags;
      this.years = years;
    }
  }

  private final SavedStateHandle mState;
  private final MutableLiveData<Request> mRequest = new MutableLiveData<>();
  private final MediatorLiveData<Results> mResults = new MediatorLiveData<>();
  private final MutableLiveData<Choices> mChoices = new MutableLiveData<>();
  private final ExecutorService mWorker = Executors.newSingleThreadExecutor();
  private final Handler mMain = new Handler(Looper.getMainLooper());
  private final LatestJob<Results> mSearch = new LatestJob<>(mWorker, mMain::post);
  private final LatestJob<Choices> mCollect = new LatestJob<>(mWorker, mMain::post);
  /** The diary, oldest first; null until loaded. */
  @Nullable private List<EntryRow> mRows;

  public SearchViewModel(@NonNull SavedStateHandle state) {
    mState = state;
    mRequest.setValue(currentRequest());
    mResults.addSource(mRequest, request -> search());
    mResults.addSource(DiaryRepository.getInstance().getRows(), rows -> {
      if (rows == null) return;
      mRows = rows;
      search();
      mCollect.run(() -> new Choices(TagUse.of(rows), years(rows)), mChoices::setValue);
    });
  }

  private void search() {
    List<EntryRow> rows = mRows;
    if (rows == null) return;
    Request request = currentRequest();
    mSearch.run(() -> new Results(request, EntrySearch.find(rows, request.query, request.filter)),
        mResults::setValue);
  }

  @Override
  protected void onCleared() {
    mWorker.shutdown();
  }

  /**
   * Sets query and filter from the screen's arguments, the first time only.
   *
   * @return whether this was the first time, so the screen has just been opened
   */
  boolean init(@Nullable String query, @Nullable String filter) {
    if (Boolean.TRUE.equals(mState.get(KEY_INITIALISED))) return false;
    mState.set(KEY_INITIALISED, true);
    if (query != null) setQuery(query);
    setFilter(SearchFilter.decode(filter));
    return true;
  }

  /** Delivers nothing until the diary has been read. */
  @NonNull
  public LiveData<Results> getResults() {
    return mResults;
  }

  /** The entries found, latest first; empty when nothing is searched for or nothing was found. */
  @NonNull
  public List<UUID> resultIds() {
    List<UUID> ids = new ArrayList<>();
    Results results = mResults.getValue();
    if (results == null || results.request.isIdle()) return ids;
    for (EntryRow row : results.rows) ids.add(row.id);
    return ids;
  }

  /** Query and filter as they are now; the results follow a little later. */
  @NonNull
  public LiveData<Request> getRequest() {
    return mRequest;
  }

  /** Delivers nothing until the diary has been read. */
  @NonNull
  public LiveData<Choices> getChoices() {
    return mChoices;
  }

  @NonNull
  public String getQuery() {
    String query = mState.get(KEY_QUERY);
    return query == null ? "" : query;
  }

  @NonNull
  public SearchFilter getFilter() {
    return SearchFilter.decode(mState.get(KEY_FILTER));
  }

  public void setQuery(@NonNull String query) {
    if (query.equals(getQuery())) return;
    mState.set(KEY_QUERY, query);
    mRequest.setValue(currentRequest());
  }

  public void setFilter(@NonNull SearchFilter filter) {
    if (filter.equals(getFilter())) return;
    mState.set(KEY_FILTER, filter.encode());
    mRequest.setValue(currentRequest());
  }

  private Request currentRequest() {
    return new Request(getQuery(), getFilter());
  }

  @NonNull
  private static List<Integer> years(@NonNull List<EntryRow> rows) {
    TreeSet<Integer> years = new TreeSet<>(Collections.<Integer>reverseOrder());
    for (EntryRow row : rows) years.add(row.year);
    return new ArrayList<>(years);
  }
}
