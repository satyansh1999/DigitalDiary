package androidsamples.java.DigitalDiary;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Objects;

import androidx.fragment.app.FragmentFactory;
import androidx.fragment.app.testing.FragmentScenario;
import androidx.navigation.Navigation;
import androidx.navigation.testing.TestNavHostController;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.espresso.action.ViewActions;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import static androidx.test.espresso.Espresso.onView;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

/**
 * Instrumented (on-device) navigation test. Despite its name it launches {@link DayFragment}
 * and checks that tapping its "add" FAB ({@code btn_add_day}) navigates to
 * {@link DayEditFragment}. Run with {@code ./gradlew connectedDebugAndroidTest}.
 *
 * <p><b>Known broken:</b> this test compiles but will fail at runtime because:
 * <ul>
 *   <li>{@link DayFragment#onCreate} requires the Safe Args argument {@code group}; launching it
 *       with {@code null} arguments throws (pass a Bundle from
 *       {@code new DayFragmentArgs.Builder(uuid).build().toBundle()}).</li>
 *   <li>{@link DayFragment#onAttach} casts its host to {@link DayFragment.Callbacks}, but
 *       FragmentScenario's host Activity does not implement it (ClassCastException).</li>
 *   <li>{@link DayFragment#addNewEntry} navigates through the static
 *       {@link MainActivity#navController} (null here) rather than
 *       {@code Navigation.findNavController(view)}, so the {@link TestNavHostController} set
 *       below is never used. Also {@link MainActivity#getMonthYear} depends on MainActivity
 *       having run.</li>
 * </ul>
 * Fixing it requires the app to look up its NavController from the view/fragment and to tolerate
 * hosts that don't implement the callback interfaces.
 */
// TODO: rename to DayFragmentTest and fix the issues listed above.
@RunWith(AndroidJUnit4.class)
public class DayEditFragmentTest {
  @Test
  public void testNavigationToEntryListFragment() {
    // Create a TestNavHostController
    TestNavHostController navController = new TestNavHostController(
        ApplicationProvider.getApplicationContext());

    FragmentScenario<DayFragment> entryDetailsFragmentFragmentScenario
        = FragmentScenario.launchInContainer(DayFragment.class, null, R.style.Theme_DigitalDiary, (FragmentFactory) null);

    entryDetailsFragmentFragmentScenario.onFragment(fragment -> {
      // Set the graph on the TestNavHostController
      navController.setGraph(R.navigation.nav_graph);

      // Make the NavController available via the findNavController() APIs
      Navigation.setViewNavController(fragment.requireView(), navController);
    });

    // Verify that performing a click changes the NavController's state
    onView(ViewMatchers.withId(R.id.btn_add_day)).perform(ViewActions.click());
    assertThat(Objects.requireNonNull(navController.getCurrentDestination()).getId(), is(R.id.DayEditFragment));

  }
}