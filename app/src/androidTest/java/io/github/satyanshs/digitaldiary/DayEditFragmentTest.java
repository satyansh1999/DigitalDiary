package io.github.satyanshs.digitaldiary;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentFactory;
import androidx.fragment.app.testing.FragmentScenario;
import androidx.lifecycle.ViewModelStore;
import androidx.navigation.Navigation;
import androidx.navigation.testing.TestNavHostController;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Instrumented tests of {@link DayEditFragment} against the app's real database (each test makes
 * its own month and deletes it afterwards): an autosaved draft newer than the entry is offered
 * back ("Restore unsaved draft?") and restored; Save of an entry deleted meanwhile (B9) offers
 * "Save as new" instead of doing nothing.
 */
@RunWith(AndroidJUnit4.class)
public class DayEditFragmentTest {
  private static final long TIMEOUT_MS = 30_000;

  private final DiaryRepository mRepository = DiaryRepository.getInstance();
  private DiaryEntry mFolder;
  private DiaryEntry mEntry;

  @Before
  public void setUp() throws Exception {
    mFolder = new DiaryEntry();
    mFolder.setMonth(0);
    mFolder.setYear(1999);
    DayEditFragmentTest.<DiaryEntry>await(cb -> mRepository.insert(mFolder, cb));
    mEntry = new DiaryEntry();
    mEntry.setGroup(mFolder.getId());
    mEntry.setDesc("Saved title");
    mEntry.setText("Saved text");
    mEntry.setYear(1999);
    mEntry.setMonth(0);
    mEntry.setDay(5);
    DayEditFragmentTest.<DiaryEntry>await(cb -> mRepository.insert(mEntry, cb));
  }

  @After
  public void tearDown() throws Exception {
    DayEditFragmentTest.<Integer>await(cb -> mRepository.deleteFolder(mFolder.getId(), cb));
  }

  @Test
  public void newerDraftIsOfferedAndRestored() throws Exception {
    EntryDraft draft = new EntryDraft(mFolder.getId(), mEntry.getId());
    draft.title = "Draft title";
    draft.text = "Draft text";
    draft.year = 1999;
    draft.month = 0;
    draft.day = 5;
    draft.mood = 4;
    Thread.sleep(5); // the draft's timestamp must be later than the entry's
    DayEditFragmentTest.<Void>await(cb -> mRepository.saveDraft(draft, cb));

    FragmentScenario<DayEditFragment> scenario = launchEditor();
    onView(withText(R.string.draft_restore_title)).inRoot(isDialog()).check(matches(isDisplayed()));
    onView(withText(R.string.action_restore)).inRoot(isDialog()).perform(click());

    waitForTitle(scenario, "Draft title");
    scenario.onFragment(f -> assertEquals("Draft text",
        ((EditText) f.requireView().findViewById(R.id.edit_entry_body)).getText().toString()));
  }

  @Test
  public void savingAnEntryDeletedMeanwhileOffersSaveAsNew() throws Exception {
    FragmentScenario<DayEditFragment> scenario = launchEditor();
    waitForTitle(scenario, "Saved title");

    DayEditFragmentTest.<Boolean>await(cb -> mRepository.delete(mEntry, cb));
    InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    Thread.sleep(500); // let the entry's LiveData emit null
    scenario.onFragment(DayEditFragment::save);

    onView(withText(R.string.save_entry_gone_title)).inRoot(isDialog()).check(matches(isDisplayed()));
    onView(withText(R.string.action_save_as_new)).inRoot(isDialog()).check(matches(isDisplayed()));
  }

  // ===== Helpers =====

  private FragmentScenario<DayEditFragment> launchEditor() {
    Bundle args = new DayEditFragmentArgs.Builder(mFolder.getId())
        .setEntryId(mEntry.getId()).build().toBundle();
    TestNavHostController navController =
        new TestNavHostController(ApplicationProvider.getApplicationContext());
    return FragmentScenario.launchInContainer(DayEditFragment.class, args, R.style.Theme_DigitalDiary,
        new FragmentFactory() {
          @NonNull
          @Override
          public Fragment instantiate(@NonNull ClassLoader classLoader, @NonNull String className) {
            Fragment fragment = super.instantiate(classLoader, className);
            if (fragment instanceof DayEditFragment) {
              fragment.getViewLifecycleOwnerLiveData().observeForever(owner -> {
                if (owner != null) {
                  navController.setViewModelStore(new ViewModelStore());
                  navController.setGraph(R.navigation.nav_graph);
                  navController.setCurrentDestination(R.id.dayEditFragment, args);
                  Navigation.setViewNavController(fragment.requireView(), navController);
                }
              });
            }
            return fragment;
          }
        });
  }

  /** Polls until the title field shows {@code expected} (Room loads on a background thread). */
  private static void waitForTitle(FragmentScenario<DayEditFragment> scenario, String expected)
      throws InterruptedException {
    long end = System.currentTimeMillis() + TIMEOUT_MS;
    AtomicReference<String> title = new AtomicReference<>();
    while (System.currentTimeMillis() < end) {
      scenario.onFragment(f -> title.set(
          ((EditText) f.requireView().findViewById(R.id.edit_entry_title)).getText().toString()));
      if (expected.equals(title.get())) return;
      Thread.sleep(100);
    }
    assertEquals(expected, title.get());
  }

  private interface Call<T> {
    void run(DiaryRepository.ResultCallback<T> callback);
  }

  /** Runs a repository call and waits for its callback; fails on error or timeout. */
  @Nullable
  private static <T> T await(Call<T> call) throws Exception {
    CountDownLatch done = new CountDownLatch(1);
    AtomicReference<T> value = new AtomicReference<>();
    AtomicReference<Exception> error = new AtomicReference<>();
    InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
        call.run(new DiaryRepository.ResultCallback<T>() {
          @Override
          public void onSuccess(@Nullable T result) {
            value.set(result);
            done.countDown();
          }

          @Override
          public void onError(@NonNull Exception e) {
            error.set(e);
            done.countDown();
          }
        }));
    assertTrue("timed out", done.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
    if (error.get() != null) throw error.get();
    return value.get();
  }
}
