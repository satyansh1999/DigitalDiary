package androidsamples.java.DigitalDiary;

import android.annotation.SuppressLint;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.navigation.NavController;
import androidx.navigation.NavDirections;
import androidx.navigation.fragment.NavHostFragment;

import java.util.HashMap;
import java.util.UUID;

/**
 * Single host Activity for all diary screens, started by {@link LockScreenActivity} after the
 * correct PIN is entered. It is not exported (see AndroidManifest.xml), so other apps cannot
 * start it directly. Whenever it starts while {@link AppLock} reports the app as locked, it puts
 * {@link LockScreenActivity} on top of itself again (see {@link #onStart()}).
 *
 * <p>Its layout ({@code activity_main.xml}) contains a {@link NavHostFragment} driven by
 * {@code res/navigation/nav_graph.xml}: {@link MonthFragment} (start) &rarr;
 * {@link MonthPicker} / {@link DayFragment} &rarr; {@link DayViewFragment} &rarr;
 * {@link DayEditFragment} &rarr; {@link DatePickerFragment}.
 *
 * <p>It implements the fragments' callback interfaces ({@link MonthFragment.GroupCallbacks},
 * {@link DayFragment.Callbacks}) and performs those navigations with Safe Args
 * {@code *Directions} classes (generated at build time from nav_graph.xml).
 *
 * <p>It also exposes a few static helpers/fields used across the UI: {@link #navController},
 * {@link #grp} (the month-folder sentinel UUID), {@link #getMonthYear(int, int)} and
 * {@link #getSuperscript(int)}.
 */
public class MainActivity extends AppCompatActivity implements MonthFragment.GroupCallbacks, DayFragment.Callbacks {
  private static final String TAG = "MainActivity";
  /**
   * The NavController of the NavHostFragment, stored statically so fragments, view holders and
   * click listeners can navigate with {@code MainActivity.navController.navigate(...)}.
   * Re-assigned on every {@link #onCreate}.
   */
  // NOTE: a static reference to a NavController holds the Activity/Context (hence the
  //  StaticFieldLeak suppression) and couples every fragment to this Activity, which also
  //  defeats TestNavHostController in tests. Prefer NavHostFragment.findNavController(fragment).
  @SuppressLint("StaticFieldLeak")
  public static NavController navController;
  /** 0-based month index &rarr; English month name; filled in {@link #onCreate}. */
  private static HashMap<Integer, String> monthMap = new HashMap<>();
  /**
   * Sentinel "group" value that marks a {@link DiaryEntry} row as a <b>month folder</b> rather
   * than a day entry. Also hard-coded in {@link DiaryEntry#DiaryEntry()}; it is persisted in the
   * DB and in CSV exports, so it must never change.
   */
  // NOTE: mutable public static; should be a 'static final' constant (ideally on DiaryEntry).
  public static UUID grp = UUID.fromString("843e44ed-6e97-4930-858f-12ead8dea0bf");

  /**
   * Inflates the NavHost layout, captures its {@link NavController} into {@link #navController},
   * forces light theme, and populates the month-name map.
   */
  // NOTE: @RequiresApi(Q) is misleading - minSdk is 21 and nothing here needs API 29; it only
  //  silences lint. It has no runtime effect.
  @RequiresApi(api = Build.VERSION_CODES.Q)
  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    Log.d(TAG, "Entered MainActivity");
    // Dark mode is not supported by the colour resources, so always use the light theme.
    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
    setContentView(R.layout.activity_main);

    NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
    assert navHostFragment != null;
    navController = navHostFragment.getNavController();

    // NOTE: getMonthYear() returns "null, <year>" if called before this runs (e.g. a fragment
    //  launched in isolation by a test). A static initializer or a string-array resource
    //  would be safer, and localisable.
    monthMap.put(0,"January");
    monthMap.put(1,"February");
    monthMap.put(2,"March");
    monthMap.put(3,"April");
    monthMap.put(4,"May");
    monthMap.put(5,"June");
    monthMap.put(6,"July");
    monthMap.put(7,"August");
    monthMap.put(8,"September");
    monthMap.put(9,"October");
    monthMap.put(10,"November");
    monthMap.put(11,"December");
  }

  /**
   * Re-lock check. Runs on every start, including when the app returns from the background and
   * when Android recreates this Activity directly (for example from Recents after the process was
   * killed, which starts a new, locked process). If {@link AppLock#isLocked()}, the lock screen is
   * shown on top in relock mode; this Activity and its back stack stay underneath, so a correct
   * PIN returns the user to where they were.
   */
  @Override
  protected void onStart() {
    super.onStart();
    if (AppLock.isLocked()) {
      Log.d(TAG, "App is locked; showing lock screen");
      startActivity(LockScreenActivity.newRelockIntent(this));
      overridePendingTransition(0, 0);
    }
  }

  /** {@link DayFragment.Callbacks}: opens the read-only {@link DayViewFragment} for a day entry. */
  @Override
  public void onEntrySelected(UUID entryId) {
    Log.d(TAG, "Entry selected: " + entryId);
    NavDirections action = DayFragmentDirections.actionDayFragmentToDayViewFragment(entryId);
    navController.navigate(action);
  }

  /**
   * {@link MonthFragment.GroupCallbacks}: opens {@link MonthPicker} to create a month folder
   * ({@code edit == false}, {@code id} unused) or to change an existing one ({@code edit == true}).
   */
  @Override
  public void onMonthAdded(UUID id, boolean edit) {
    Log.d(TAG, "Group added: " + id);
    NavDirections action = MonthFragmentDirections.monthAddedAction(id,edit);
    MainActivity.navController.navigate(action);
  }

  /** {@link MonthFragment.GroupCallbacks}: opens {@link DayFragment} listing a folder's entries. */
  @Override
  public void onMonthSelected(UUID id) {
    Log.d(TAG, "Group selected: " + id);
    NavDirections action = MonthFragmentDirections.groupSelectedAction(id);
    navController.navigate(action);
  }

  /**
   * @param day day of month (1-31)
   * @return the English ordinal suffix shown after the day number: "st", "nd", "rd" or "th"
   *         (11, 12 and 13 correctly get "th").
   */
  public static String getSuperscript(int day){
    if(day == 1 || day == 21 || day == 31) return "st";
    if(day == 2 || day == 22) return "nd";
    if(day == 3 || day == 23) return "rd";
    return "th";
  }

  /**
   * @param month 0-based month (0 = January)
   * @param year  four-digit year
   * @return e.g. {@code "March, 2021"}; used as the title of month folders and day entries.
   */
  public static String getMonthYear(int month, int year){
    return monthMap.get(month) + ", " + year;
  }
}