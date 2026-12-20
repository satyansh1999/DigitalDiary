package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * State of the search screen ({@link SearchFragment}): the query and the filters, kept in the
 * {@link SavedStateHandle} so they survive rotation and process death, and the results of
 * {@link DiaryRepository#search} for them.
 *
 * <p>With a blank query and no filter the screen is idle: {@link #getResults()} delivers a
 * {@link Results} with {@code idle == true} and no rows instead of listing the whole diary.
 */
public class SearchViewModel extends ViewModel {
  // Keys must differ from the screen's nav arguments, which the SavedStateHandle also holds.
  private static final String KEY_QUERY = "search_query";
  private static final String KEY_FAVOURITES = "search_favourites";
  private static final String KEY_MOOD = "search_mood";
  private static final String KEY_YEAR = "search_year";
  private static final String KEY_INITIALISED = "search_initialised";

  /** What is being searched for. */
  public static final class Request {
    @NonNull public final String query;
    @NonNull public final SearchFilter filter;

    Request(@NonNull String query, @NonNull SearchFilter filter) {
      this.query = query;
      this.filter = filter;
    }

    /** @return true for a blank query without filters. */
    public boolean isIdle() {
      return query.trim().isEmpty() && filter.isEmpty();
    }
  }

  /** Rows found for a {@link Request}. */
  public static final class Results {
    @NonNull public final Request request;
    @NonNull public final List<EntryPreview> rows;

    Results(@NonNull Request request, @NonNull List<EntryPreview> rows) {
      this.request = request;
      this.rows = rows;
    }

    public boolean isIdle() {
      return request.isIdle();
    }
  }

  private final SavedStateHandle mState;
  private final DiaryRepository mRepository;
  private final MutableLiveData<Request> mRequest = new MutableLiveData<>();
  private final LiveData<Results> mResults;
  private final LiveData<List<Integer>> mYears;

  public SearchViewModel(@NonNull SavedStateHandle state) {
    this(state, DiaryRepository.getInstance());
  }

  SearchViewModel(@NonNull SavedStateHandle state, @NonNull DiaryRepository repository) {
    mState = state;
    mRepository = repository;
    mRequest.setValue(currentRequest());
    mResults = Transformations.switchMap(mRequest, request -> {
      if (request.isIdle()) {
        return new MutableLiveData<>(new Results(request, Collections.<EntryPreview>emptyList()));
      }
      return Transformations.map(mRepository.search(request.query, request.filter),
          rows -> new Results(request, rows == null ? Collections.<EntryPreview>emptyList() : rows));
    });
    MediatorLiveData<List<Integer>> years = new MediatorLiveData<>();
    years.addSource(mRepository.statsRows(), rows -> years.setValue(distinctYears(rows)));
    mYears = years;
  }

  /** Sets the query from the screen's {@code query} argument, the first time only. */
  void initQuery(@Nullable String query) {
    if (Boolean.TRUE.equals(mState.get(KEY_INITIALISED))) return;
    mState.set(KEY_INITIALISED, true);
    if (query != null) setQuery(query);
  }

  @NonNull
  public LiveData<Results> getResults() {
    return mResults;
  }

  /** Years that have entries, newest first (choices of the Year filter). */
  @NonNull
  public LiveData<List<Integer>> getYears() {
    return mYears;
  }

  @NonNull
  public String getQuery() {
    String query = mState.get(KEY_QUERY);
    return query == null ? "" : query;
  }

  @NonNull
  public SearchFilter getFilter() {
    Boolean favourites = mState.get(KEY_FAVOURITES);
    Integer mood = mState.get(KEY_MOOD);
    Integer year = mState.get(KEY_YEAR);
    return SearchFilter.NONE.withFavoritesOnly(Boolean.TRUE.equals(favourites))
        .withMood(mood).withYear(year);
  }

  public void setQuery(@NonNull String query) {
    if (query.equals(getQuery())) return;
    mState.set(KEY_QUERY, query);
    mRequest.setValue(currentRequest());
  }

  public void setFilter(@NonNull SearchFilter filter) {
    if (filter.equals(getFilter())) return;
    mState.set(KEY_FAVOURITES, filter.favoritesOnly);
    mState.set(KEY_MOOD, filter.mood);
    mState.set(KEY_YEAR, filter.year);
    mRequest.setValue(currentRequest());
  }

  private Request currentRequest() {
    return new Request(getQuery(), getFilter());
  }

  @NonNull
  static List<Integer> distinctYears(@Nullable List<EntryStat> rows) {
    List<Integer> years = new ArrayList<>();
    if (rows == null) return years;
    for (EntryStat row : rows) {
      if (!years.contains(row.year)) years.add(row.year);
    }
    Collections.sort(years, Collections.<Integer>reverseOrder());
    return years;
  }
}
