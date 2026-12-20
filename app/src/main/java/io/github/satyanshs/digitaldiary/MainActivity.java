package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import com.google.android.material.appbar.MaterialToolbar;

/**
 * Single host Activity for all diary screens, started by {@link LockScreenActivity} after the
 * correct PIN is entered. It is not exported (see AndroidManifest.xml), so other apps cannot
 * start it directly. Whenever it starts while {@link AppLock} reports the app as locked, it puts
 * {@link LockScreenActivity} on top of itself again (see {@link #onStart()}).
 *
 * <p>Its layout ({@code activity_main.xml}) is a {@link MaterialToolbar} (the support action bar)
 * above a {@link NavHostFragment} driven by {@code res/navigation/nav_graph.xml}:
 * {@link MonthFragment} (start) &rarr; {@link DayFragment} &rarr; {@link DayViewFragment} /
 * {@link DayEditFragment}, plus the {@link MonthPickerSheet} bottom sheet and
 * {@link SettingsFragment}. The toolbar shows each destination's label and an Up arrow on every
 * screen except the start destination ({@link NavigationUI}). Fragments navigate themselves
 * through {@link NavHelper}; this Activity holds no navigation logic.
 *
 * <p>It also hosts the backup flows ({@link BackupHost}): {@link BackupFlows} reaches the
 * {@link BackupController} created here.
 */
public class MainActivity extends AppCompatActivity implements BackupHost {

  // Security hooks (owned by the security team; keep when restyling this Activity):
  // FLAG_SECURE before setContentView, and the BackupController created in onCreate.
  private BackupController mBackupController;

  private static final String TAG = "MainActivity";

  /**
   * Marks the window secure, creates the {@link BackupController}, inflates the layout and wires
   * the toolbar to the NavController. The light/dark theme is applied app-wide by
   * {@link ThemePrefs} (from {@link DiaryApplication}); the colour theme is applied here, first.
   */
  @Override
  protected void onCreate(Bundle savedInstanceState) {
    ThemePrefs.applyColourTheme(this);
    super.onCreate(savedInstanceState);
    Log.d(TAG, "Entered MainActivity");
    SecureWindows.apply(getWindow());
    mBackupController = new BackupController(this);
    setContentView(R.layout.activity_main);
    // The editor's body field shrinks above the keyboard instead of being covered by it.
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

    MaterialToolbar toolbar = findViewById(R.id.toolbar);
    setSupportActionBar(toolbar);

    NavHostFragment navHostFragment =
        (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
    if (navHostFragment == null) throw new IllegalStateException("activity_main has no NavHostFragment");
    NavController navController = navHostFragment.getNavController();
    // The home screen is the only top-level destination (no Up arrow there).
    AppBarConfiguration appBarConfiguration = new AppBarConfiguration.Builder(R.id.monthFragment).build();
    NavigationUI.setupActionBarWithNavController(this, navController, appBarConfiguration);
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

  /**
   * Toolbar Up arrow: handled exactly like the system Back button, so screens that intercept
   * Back (the editor's "Discard changes?" dialog) also intercept Up. Within this single-activity
   * graph, Up and Back always lead to the same screen.
   */
  @Override
  public boolean onSupportNavigateUp() {
    getOnBackPressedDispatcher().onBackPressed();
    return true;
  }

  @NonNull
  @Override
  public BackupController getBackupController() {
    return mBackupController;
  }
}
