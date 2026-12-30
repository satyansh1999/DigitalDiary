package io.github.satyanshs.digitaldiary;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentFactory;
import androidx.fragment.app.testing.FragmentScenario;
import androidx.lifecycle.ViewModelStore;
import androidx.navigation.NavDestination;
import androidx.navigation.Navigation;
import androidx.navigation.testing.TestNavHostController;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Instrumented (on-device) tests of {@link DayFragment} on its own: the "New entry" FAB
 * ({@code fab_new_entry}) navigates to {@link DayEditFragment}, and a draft for a new entry in the
 * month shows the "Unsaved draft" card.
 * Run with {@code ./gradlew connectedDebugAndroidTest}.
 *
 * <p>The fragment gets a {@link TestNavHostController} as soon as its view exists (before
 * {@code onViewCreated}, which already uses the NavController and its back-stack
 * SavedStateHandle, hence the ViewModelStore), positioned on
 * {@code dayFragment} so that {@link NavHelper#navigate} finds {@code addEntryAction}. Each
 * test makes its own month and deletes it afterwards.
 */
@RunWith(AndroidJUnit4.class)
public class DayFragmentTest {

  private final DiaryRepository mRepository = DiaryRepository.getInstance();
  private DiaryEntry mFolder;

  @Before
  public void setUp() throws Exception {
    mFolder = new DiaryEntry();
    mFolder.setMonth(11);
    mFolder.setYear(1998);
    CountDownLatch saved = new CountDownLatch(1);
    mRepository.insert(mFolder, new DiaryRepository.ResultCallback<DiaryEntry>() {
      @Override public void onSuccess(DiaryEntry result) { saved.countDown(); }
      @Override public void onError(Exception e) { saved.countDown(); }
    });
    assertThat(saved.await(30, TimeUnit.SECONDS), is(true));
  }

  @After
  public void tearDown() {
    mRepository.deleteFolder(mFolder.getId());
  }

  @Test
  public void fabNavigatesToEditScreen() throws Exception {
    TestNavHostController navController =
        launch(new DayFragmentArgs.Builder(mFolder.getId()).build().toBundle());
    long end = System.currentTimeMillis() + 30_000;
    // The button works once the month has been read.
    while (navController.getCurrentDestination().getId() != R.id.dayEditFragment
        && System.currentTimeMillis() < end) {
      onView(withId(R.id.fab_new_entry)).perform(click());
      Thread.sleep(100);
    }
    NavDestination destination = Objects.requireNonNull(navController.getCurrentDestination());
    assertThat(destination.getId(), is(R.id.dayEditFragment));
  }

  /** A draft for a new entry in the month (crash, kill, lockout) shows the "Unsaved draft" card. */
  @Test
  public void newEntryDraftShowsTheDraftCard() throws Exception {
    EntryDraft draft = EntryDraft.forNew(EntryDraft.newKey());
    draft.text = "Unsaved words";
    draft.year = 1998;
    draft.month = 11;
    draft.day = 20;
    mRepository.saveDraft(draft);
    try {
      launch(new DayFragmentArgs.Builder(mFolder.getId()).build().toBundle());
      long end = System.currentTimeMillis() + 30_000;
      while (System.currentTimeMillis() < end) {
        try {
          onView(withId(R.id.card_draft)).check(matches(isDisplayed()));
          break;
        } catch (AssertionError notYet) {
          Thread.sleep(100);
        }
      }
      onView(withId(R.id.card_draft)).check(matches(isDisplayed()));
      onView(withId(R.id.button_draft_continue)).check(matches(isDisplayed()));
    } finally {
      mRepository.clearDraft(null, draft.key);
    }
  }

  /** Launches DayFragment with a TestNavHostController positioned on {@code dayFragment}. */
  private static TestNavHostController launch(Bundle args) {
    TestNavHostController navController =
        new TestNavHostController(ApplicationProvider.getApplicationContext());

    FragmentScenario.launchInContainer(DayFragment.class, args, R.style.Theme_DigitalDiary,
        new FragmentFactory() {
          @NonNull
          @Override
          public Fragment instantiate(@NonNull ClassLoader classLoader, @NonNull String className) {
            Fragment fragment = super.instantiate(classLoader, className);
            if (fragment instanceof DayFragment) {
              fragment.getViewLifecycleOwnerLiveData().observeForever(owner -> {
                if (owner != null) {
                  // Back-stack SavedStateHandles (NavHelper.showMessages) need a ViewModelStore.
                  navController.setViewModelStore(new ViewModelStore());
                  navController.setGraph(R.navigation.nav_graph);
                  navController.setCurrentDestination(R.id.dayFragment, args);
                  Navigation.setViewNavController(fragment.requireView(), navController);
                }
              });
            }
            return fragment;
          }
        });
    return navController;
  }
}
