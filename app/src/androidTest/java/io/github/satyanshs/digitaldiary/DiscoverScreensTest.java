package io.github.satyanshs.digitaldiary;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.swipeLeft;
import static androidx.test.espresso.action.ViewActions.swipeRight;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isChecked;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.fragment.app.testing.FragmentScenario;
import androidx.test.espresso.action.GeneralClickAction;
import androidx.test.espresso.action.Press;
import androidx.test.espresso.action.Tap;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Calendar;
import java.util.Locale;

/**
 * Instrumented smoke tests of the Discover screens, launched on their own (no navigation needed
 * until something is tapped): the calendar shows the month of its arguments, moves with ›, and has
 * a year view; the search screen pre-fills its {@code query} argument; the statistics screen opens
 * on the year of its argument. Both keep their state across recreation.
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
  public void calendarYearViewStepsAndSurvivesRecreation() {
    Bundle args = new CalendarFragmentArgs.Builder().setYear(2024).setMonth(1).build().toBundle();
    FragmentScenario<CalendarFragment> scenario =
        FragmentScenario.launchInContainer(CalendarFragment.class, args, R.style.Theme_DigitalDiary);
    onView(withId(R.id.button_calendar_year)).perform(click());
    onView(withId(R.id.button_calendar_title)).check(matches(withText("2024")));
    onView(withId(R.id.button_calendar_previous)).perform(click());
    scenario.recreate();
    onView(withId(R.id.button_calendar_title)).check(matches(withText("2023")));
    onView(withId(R.id.year_calendar)).check(matches(isDisplayed()));
    onView(withId(R.id.button_calendar_year)).check(matches(isChecked()));

    // Back in the month view: the same month of the year that was shown.
    onView(withId(R.id.button_calendar_month)).perform(click());
    onView(withId(R.id.button_calendar_title))
        .check(matches(withText(DateLabels.monthYear(1, 2023, Locale.getDefault()))));
  }

  @Test
  public void calendarYearColumnOpensMonthWithDayHighlighted() {
    Bundle args = new CalendarFragmentArgs.Builder().setYear(2024).setMonth(1).build().toBundle();
    FragmentScenario<CalendarFragment> scenario =
        FragmentScenario.launchInContainer(CalendarFragment.class, args, R.style.Theme_DigitalDiary);
    onView(withId(R.id.button_calendar_year)).perform(click());
    onView(withId(R.id.year_calendar)).perform(new GeneralClickAction(Tap.SINGLE, view -> {
      int[] at = new int[2];
      view.getLocationOnScreen(at);
      // December, the row of the 3rd (the first of the 32 rows has the names of the months).
      return new float[]{at[0] + ((YearMoodsView) view).centreOf(11),
          at[1] + 3.5f * view.getHeight() / 32};
    }, Press.PINPOINT, InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.BUTTON_PRIMARY));
    onView(withId(R.id.button_calendar_title))
        .check(matches(withText(DateLabels.monthYear(11, 2024, Locale.getDefault()))));
    scenario.onFragment(fragment -> {
      CalendarGrid grid = CalendarGrid.of(2024, 11, Calendar.getInstance().getFirstDayOfWeek());
      LinearLayout rows = fragment.requireView().findViewById(R.id.grid_calendar);
      LinearLayout row = (LinearLayout) rows.getChildAt(grid.cellOf(3) / CalendarGrid.COLUMNS);
      assertTrue(row.getChildAt(grid.cellOf(3) % CalendarGrid.COLUMNS).isSelected());
    });
  }

  @Test
  public void calendarSwipeChangesMonth() {
    Bundle args = new CalendarFragmentArgs.Builder().setYear(2024).setMonth(1).build().toBundle();
    FragmentScenario.launchInContainer(CalendarFragment.class, args, R.style.Theme_DigitalDiary);
    boolean rtl = TextUtils.getLayoutDirectionFromLocale(Locale.getDefault())
        == View.LAYOUT_DIRECTION_RTL;
    onView(withId(R.id.swipe_calendar)).perform(rtl ? swipeRight() : swipeLeft());
    onView(withId(R.id.button_calendar_title))
        .check(matches(withText(DateLabels.monthYear(2, 2024, Locale.getDefault()))));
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

  @Test
  public void statsOpensOnYearArgumentAndKeepsPeriod() {
    // Without entries the period is hidden, but it is set all the same.
    Bundle args = new StatsFragmentArgs.Builder().setYear(2024).build().toBundle();
    FragmentScenario<StatsFragment> scenario =
        FragmentScenario.launchInContainer(StatsFragment.class, args, R.style.Theme_DigitalDiary);
    onView(withId(R.id.text_stats_period)).check(matches(withText("2024")));
    onView(withId(R.id.chip_stats_year)).check(matches(isChecked()));
    scenario.onFragment(fragment ->
        fragment.requireView().findViewById(R.id.button_stats_previous).performClick());
    scenario.recreate();
    onView(withId(R.id.text_stats_period)).check(matches(withText("2023")));
    onView(withId(R.id.chip_stats_year)).check(matches(isChecked()));
  }
}
