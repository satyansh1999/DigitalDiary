package io.github.satyanshs.digitaldiary;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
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

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Objects;
import java.util.UUID;

/**
 * Instrumented (on-device) navigation test: launches {@link DayFragment} on its own and checks
 * that its "New entry" FAB ({@code fab_new_entry}) navigates to {@link DayEditFragment}.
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

    onView(withId(R.id.fab_new_entry)).perform(click());

    NavDestination destination = Objects.requireNonNull(navController.getCurrentDestination());
    assertThat(destination.getId(), is(R.id.dayEditFragment));
  }
}
