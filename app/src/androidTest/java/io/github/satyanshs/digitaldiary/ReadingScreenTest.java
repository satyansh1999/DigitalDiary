package io.github.satyanshs.digitaldiary;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentFactory;
import androidx.fragment.app.testing.FragmentScenario;
import androidx.lifecycle.ViewModelStore;
import androidx.navigation.Navigation;
import androidx.navigation.testing.TestNavHostController;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Instrumented test of the reading screen ({@link DayViewFragment}) against the app's real
 * database: the bar goes to the next entry by date, also after the screen was recreated. The test
 * makes its own month and deletes it afterwards.
 */
@RunWith(AndroidJUnit4.class)
public class ReadingScreenTest {
  private static final long TIMEOUT_MS = 30_000;

  private final DiaryRepository mRepository = DiaryRepository.getInstance();
  private DiaryEntry mFolder;
  private DiaryEntry mFirst;

  @Before
  public void setUp() throws Exception {
    mFolder = new DiaryEntry();
    mFolder.setYear(1997);
    mFolder.setMonth(4);
    insert(mFolder);
    // Written in another order than their dates.
    entry("Second", 7);
    mFirst = entry("First", 3);
  }

  @After
  public void tearDown() {
    mRepository.deleteFolder(mFolder.getId());
  }

  private DiaryEntry entry(String title, int day) throws Exception {
    DiaryEntry entry = new DiaryEntry();
    entry.setGroup(mFolder.getId());
    entry.setDesc(title);
    entry.setText("Text of " + title);
    entry.setYear(1997);
    entry.setMonth(4);
    entry.setDay(day);
    insert(entry);
    return entry;
  }

  private void insert(DiaryEntry entry) throws Exception {
    CountDownLatch saved = new CountDownLatch(1);
    mRepository.insert(entry, new DiaryRepository.ResultCallback<DiaryEntry>() {
      @Override public void onSuccess(DiaryEntry result) { saved.countDown(); }
      @Override public void onError(Exception e) { }
    });
    assertTrue(saved.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
  }

  @Test
  public void barOpensTheNextEntryByDate() throws Exception {
    Bundle args = new DayViewFragmentArgs.Builder(mFirst.getId()).build().toBundle();
    FragmentScenario<DayViewFragment> scenario = FragmentScenario.launchInContainer(
        DayViewFragment.class, args, R.style.Theme_DigitalDiary, factory(args));
    waitForTitle(scenario, "First");
    onView(withId(R.id.button_next_entry)).perform(click());
    waitForTitle(scenario, "Second");
    scenario.recreate();
    waitForTitle(scenario, "Second");
  }

  /** The title on the page shown. */
  private static void waitForTitle(FragmentScenario<DayViewFragment> scenario, String title)
      throws Exception {
    AtomicReference<String> shown = new AtomicReference<>("");
    long end = System.currentTimeMillis() + TIMEOUT_MS;
    while (!title.equals(shown.get()) && System.currentTimeMillis() < end) {
      Thread.sleep(100);
      scenario.onFragment(fragment -> {
        View pager = fragment.requireView().findViewById(R.id.pager_entries);
        Rect visible = new Rect();
        ArrayList<View> titles = new ArrayList<>();
        pager.findViewsWithText(titles, title, View.FIND_VIEWS_WITH_TEXT);
        for (View view : titles) {
          if (view.getId() == R.id.text_entry_title && view.isShown()
              && view.getGlobalVisibleRect(visible) && visible.width() > pager.getWidth() / 2) {
            shown.set(((TextView) view).getText().toString());
          }
        }
      });
    }
    assertEquals(title, shown.get());
  }

  /** Gives the screen a NavController that stands on it, as in {@link DayFragmentTest}. */
  private static FragmentFactory factory(Bundle args) {
    return new FragmentFactory() {
      @NonNull
      @Override
      public Fragment instantiate(@NonNull ClassLoader classLoader, @NonNull String className) {
        Fragment fragment = super.instantiate(classLoader, className);
        if (fragment instanceof DayViewFragment) {
          fragment.getViewLifecycleOwnerLiveData().observeForever(owner -> {
            if (owner == null) return;
            TestNavHostController nav =
                new TestNavHostController(ApplicationProvider.getApplicationContext());
            nav.setViewModelStore(new ViewModelStore());
            nav.setGraph(R.navigation.nav_graph);
            nav.setCurrentDestination(R.id.dayViewFragment, args);
            Navigation.setViewNavController(fragment.requireView(), nav);
          });
        }
        return fragment;
      }
    };
  }
}
