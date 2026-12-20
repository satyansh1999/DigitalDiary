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

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Objects;
import java.util.UUID;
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
 * {@code dayFragment} so that {@link NavHelper#navigate} finds {@code addEntryAction}. The
 * folder id is random, so the month is simply empty; the test only reads the database.
 */
@RunWith(AndroidJUnit4.class)
public class DayFragmentTest {

  @Test
  public void fabNavigatesToEditScreen() {
    Bundle args = new DayFragmentArgs.Builder(UUID.randomUUID()).build().toBundle();
    TestNavHostController navController = launch(args);

    onView(withId(R.id.fab_new_entry)).perform(click());

    NavDestination destination = Objects.requireNonNull(navController.getCurrentDestination());
    assertThat(destination.getId(), is(R.id.dayEditFragment));
  }

  /** A draft for a new entry in the month (crash, kill, lockout) shows the "Unsaved draft" card. */
  @Test
  public void newEntryDraftShowsTheDraftCard() throws Exception {
    UUID folderId = UUID.randomUUID();
    EntryDraft draft = new EntryDraft(folderId, null);
    draft.text = "Unsaved words";
    draft.year = 2026;
    draft.month = 11;
    draft.day = 20;
    DiaryRepository repository = DiaryRepository.getInstance();
    CountDownLatch saved = new CountDownLatch(1);
    InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
        repository.saveDraft(draft, new DiaryRepository.ResultCallback<Void>() {
          @Override public void onSuccess(Void result) { saved.countDown(); }
          @Override public void onError(Exception e) { saved.countDown(); }
        }));
    assertThat(saved.await(30, TimeUnit.SECONDS), is(true));
    try {
      launch(new DayFragmentArgs.Builder(folderId).build().toBundle());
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
      InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
          repository.clearDraft(folderId, null));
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
