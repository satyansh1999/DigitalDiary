package io.github.satyanshs.digitaldiary;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.testing.FragmentScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Instrumented test of {@link ConfirmDialogFragment}: the dialog survives recreation (rotation)
 * and its answer and payload reach the host's result listener.
 */
@RunWith(AndroidJUnit4.class)
public class ConfirmDialogFragmentTest {
  private static final String KEY = "test_confirm";

  /** Host that listens for the answer on its child FragmentManager. */
  public static class Host extends Fragment {
    static volatile Bundle sResult;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
      super.onCreate(savedInstanceState);
      getChildFragmentManager().setFragmentResultListener(KEY, this,
          (key, result) -> sResult = result);
    }
  }

  @Before
  public void setUp() {
    Host.sResult = null;
  }

  private FragmentScenario<Host> showDialog() {
    FragmentScenario<Host> scenario = FragmentScenario.launchInContainer(Host.class, null,
        R.style.Theme_DigitalDiary, (androidx.fragment.app.FragmentFactory) null);
    scenario.onFragment(host -> {
      Bundle payload = new Bundle();
      payload.putString("id", "row-42");
      assertTrue(ConfirmDialogFragment.builder(KEY)
          .title("Delete?")
          .message(R.string.action_delete)
          .positiveButton(R.string.action_delete)
          .destructive(true)
          .payload(payload)
          .show(host.getChildFragmentManager(), "confirm"));
      host.getChildFragmentManager().executePendingTransactions();
      // A second show with the same tag is ignored (double tap).
      assertFalse(ConfirmDialogFragment.builder(KEY)
          .show(host.getChildFragmentManager(), "confirm"));
    });
    return scenario;
  }

  @Test
  public void positiveAnswerSurvivesRecreation() {
    FragmentScenario<Host> scenario = showDialog();
    scenario.recreate();
    onView(withText("Delete?")).inRoot(isDialog()).check(matches(isDisplayed()));
    onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click());

    Bundle result = Host.sResult;
    assertNotNull(result);
    assertTrue(ConfirmDialogFragment.isConfirmed(result));
    assertEquals("row-42", ConfirmDialogFragment.payload(result).getString("id"));
  }

  @Test
  public void negativeAnswerIsDelivered() {
    showDialog();
    onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click());

    Bundle result = Host.sResult;
    assertNotNull(result);
    assertFalse(ConfirmDialogFragment.isConfirmed(result));
  }
}
