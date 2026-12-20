package io.github.satyanshs.digitaldiary;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.fragment.app.testing.FragmentScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Calendar;
import java.util.Locale;

/**
 * Instrumented smoke tests of the v5 Discover screens, launched on their own (no navigation
 * needed until something is tapped): the calendar shows the month of its arguments and moves
 * with ›, the search screen pre-fills its {@code query} argument, the statistics screen opens.
 */
@RunWith(AndroidJUnit4.class)
public class DiscoverScreensTest {

  @Test
  public void calendarShowsArgumentMonthAndSteps() {
    Bundle args = new CalendarFragmentArgs.Builder().setYear(2026).setMonth(11).build().toBundle();
    FragmentScenario<CalendarFragment> scenario =
        FragmentScenario.launchInContainer(CalendarFragment.class, args, R.style.Theme_DigitalDiary);
    Locale locale = Locale.getDefault();
    onView(withId(R.id.button_calendar_title))
        .check(matches(withText(DateLabels.monthYear(11, 2026, locale))));
    scenario.onFragment(fragment -> {
      LinearLayout grid = fragment.requireView().findViewById(R.id.grid_calendar);
      int expectedRows = CalendarGrid.of(2026, 11, Calendar.getInstance().getFirstDayOfWeek()).rows;
      assertEquals(expectedRows, grid.getChildCount());
      assertEquals(7, ((LinearLayout) grid.getChildAt(0)).getChildCount());
    });

    onView(withId(R.id.button_calendar_next)).perform(click());
    onView(withId(R.id.button_calendar_title))
        .check(matches(withText(DateLabels.monthYear(0, 2027, locale))));
    // Another month than the current one offers "Today".
    onView(withId(R.id.button_calendar_today)).check(matches(isDisplayed()));
  }

  @Test
  public void calendarDefaultsToCurrentMonth() {
    // Default arguments (-1/-1), as from the home toolbar.
    Bundle args = new CalendarFragmentArgs.Builder().build().toBundle();
    FragmentScenario.launchInContainer(CalendarFragment.class, args, R.style.Theme_DigitalDiary);
    Calendar today = Calendar.getInstance();
    onView(withId(R.id.button_calendar_title)).check(matches(withText(DateLabels.monthYear(
        today.get(Calendar.MONTH), today.get(Calendar.YEAR), Locale.getDefault()))));
  }

  @Test
  public void calendarKeepsMonthAcrossRecreation() {
    Bundle args = new CalendarFragmentArgs.Builder().setYear(2024).setMonth(1).build().toBundle();
    FragmentScenario<CalendarFragment> scenario =
        FragmentScenario.launchInContainer(CalendarFragment.class, args, R.style.Theme_DigitalDiary);
    onView(withId(R.id.button_calendar_previous)).perform(click());
    scenario.recreate();
    onView(withId(R.id.button_calendar_title))
        .check(matches(withText(DateLabels.monthYear(0, 2024, Locale.getDefault()))));
  }

  @Test
  public void searchPrefillsQueryArgument() {
    Bundle args = new SearchFragmentArgs.Builder().setQuery("#trip").build().toBundle();
    FragmentScenario<SearchFragment> scenario =
        FragmentScenario.launchInContainer(SearchFragment.class, args, R.style.Theme_DigitalDiary);
    scenario.onFragment(fragment -> {
      EditText field = fragment.requireView().findViewById(R.id.edit_search);
      assertEquals("#trip", field.getText().toString());
    });
    scenario.recreate();
    scenario.onFragment(fragment -> {
      EditText field = fragment.requireView().findViewById(R.id.edit_search);
      assertEquals("#trip", field.getText().toString());
    });
  }

  @Test
  public void statsOpens() {
    FragmentScenario.launchInContainer(StatsFragment.class, null, R.style.Theme_DigitalDiary);
  }
}
