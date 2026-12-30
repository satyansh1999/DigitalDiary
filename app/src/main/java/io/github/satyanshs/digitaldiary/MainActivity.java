package io.github.satyanshs.digitaldiary;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.FloatingWindow;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import androidx.navigation.NavDirections;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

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
 * <p>On the home screen the toolbar is that screen's header: a button that looks like a search
 * field instead of the title, with Lock and Settings ({@code menu_home.xml}) beside it.
 *
 * <p>A tap on the writing reminder ends here after the PIN: {@link #openRequestedEntry} opens
 * today's entry.
 *
 * <p>It also hosts the backup flows ({@link BackupHost}): {@link BackupFlows} reaches the
 * {@link BackupController} created here.
 *
 * <p>Protection (v5.0):
 * <ul>
 *   <li><b>Privacy cover.</b> The whole content ({@code main_root}: toolbar and screens) is made
 *       invisible in {@link #onStop()} and when {@link #onStart()} finds the app locked, and shown
 *       again only by an unlocked {@link #onStart()}. So when the app comes back, the frame drawn
 *       before the lock screen covers it (and the Recents preview, where the window is not secure)
 *       never shows diary text. On Android 13+ the task has no Recents snapshot either
 *       ({@code setRecentsScreenshotEnabled(false)}), so no old frame is shown while returning.</li>
 *   <li><b>Lock now</b>: a toolbar action on the home screen and in Settings; see
 *       {@link #lockNow}.</li>
 *   <li><b>Backup reminder</b>: when {@link PrivacyPrefs#shouldShowBackupReminder(long)} says a
 *       backup is due and the diary has entries, a Snackbar with an "Export" action on the home
 *       screen, at most once a day. Only inside the unlocked app; never a notification. While the
 *       automatic backup is on, {@link AutoBackupNotice} takes its place.</li>
 *   <li>The task's Recents label and icon follow the chosen launcher alias
 *       ({@link LauncherAliases#applyTaskDescription}).</li>
 * </ul>
 */
public class MainActivity extends AppCompatActivity implements BackupHost {

  // Security hooks (owned by the security team; keep when restyling this Activity):
  // FLAG_SECURE before setContentView, and the BackupController created in onCreate.
  private BackupController mBackupController;

  /** How long the backup reminder Snackbar stays (it has an action, so longer than LONG). */
  private static final int REMINDER_DURATION_MS = 8000;

  private View mContentRoot;
  private NavController mNavController;
  private View mSearchField;
  /** True while the toolbar is the home screen's header. */
  private boolean mHomeHeader;
  /** True while looking up what a tap on the reminder opens. */
  private boolean mOpeningRequest;
  /** Total number of day entries, or -1 until the first count arrives (for the reminder). */
  private int mEntryCount = -1;

  /**
   * Marks the window secure, creates the {@link BackupController}, inflates the layout and wires
   * the toolbar to the NavController. The light/dark theme is applied app-wide by
   * {@link ThemePrefs} (from {@link DiaryApplication}); the colour theme is applied here, first.
   */
  @Override
  protected void onCreate(Bundle savedInstanceState) {
    ThemePrefs.applyColourTheme(this);
    super.onCreate(savedInstanceState);
    SecureWindows.apply(getWindow());
    mBackupController = new BackupController(this);
    setContentView(R.layout.activity_main);
    mContentRoot = findViewById(R.id.main_root);
    LauncherAliases.applyTaskDescription(this);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      // No Recents snapshot of the diary (FLAG_SECURE already blanks it in release builds; this
      // also covers -PallowScreenshots debug builds, and the snapshot is never used as the
      // starting window when the app returns).
      setRecentsScreenshotEnabled(false);
    }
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
    mNavController = navController;

    mSearchField = findViewById(R.id.button_home_search);
    mSearchField.setOnClickListener(v -> navigateFromHome(MonthFragmentDirections.openSearchAction()));

    // Lock and Settings, on the home screen only. The menu is re-prepared on every destination
    // change.
    addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_home, menu);
      }

      @Override
      public void onPrepareMenu(@NonNull Menu menu) {
        menu.findItem(R.id.action_lock_now).setVisible(mHomeHeader);
        menu.findItem(R.id.action_settings).setVisible(mHomeHeader);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_lock_now) {
          lockNow();
          return true;
        } else if (item.getItemId() == R.id.action_settings) {
          navigateFromHome(MonthFragmentDirections.openSettingsAction());
          return true;
        }
        return false;
      }
    }, this);
    navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
      updateHomeHeader(controller, destination);
      if (destination.getId() == R.id.monthFragment) {
        // Posted: the home fragment's view is created after this callback.
        mContentRoot.post(this::maybeShowBackupReminder);
      }
    });

    // Entry count for the backup reminder (an empty diary needs no reminder).
    new ViewModelProvider(this).get(AppViewModel.class).getFolderSummaries().observe(this,
        summaries -> {
          mEntryCount = countEntries(summaries);
          maybeShowBackupReminder();
        });
    AutoBackup.getInstance().getState().observe(this, state -> maybeShowBackupReminder());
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
      mContentRoot.setVisibility(View.INVISIBLE);
      AutoBackupNotice.reset(this);
      startActivity(LockScreenActivity.newRelockIntent(this));
      overridePendingTransition(0, 0);
    } else {
      mContentRoot.setVisibility(View.VISIBLE);
      // Posted: since Android 10 the lifecycle counts as started only after this method.
      mContentRoot.post(this::maybeShowBackupReminder);
    }
  }

  @Override
  protected void onPostResume() {
    super.onPostResume();
    openRequestedEntry();
  }

  /**
   * After a tap on the writing reminder ({@link AppLock#requestWrite}): opens that day's entry on
   * top of the current screen. If the editor is open it is closed first, which saves its text as
   * a draft; the lookup, which comes after that, then finds it if it is the same day's.
   */
  private void openRequestedEntry() {
    int date = AppLock.writeRequest();
    if (date == 0 || mOpeningRequest) return;
    closeEditor();
    mOpeningRequest = true;
    new ViewModelProvider(this).get(AppViewModel.class).findWriteTarget(date,
        new DiaryRepository.ResultCallback<WriteTarget>() {
          @Override
          public void onSuccess(@NonNull WriteTarget target) {
            mOpeningRequest = false;
            // Rotated or gone meanwhile: the next onPostResume does it, if the request still holds.
            if (AppLock.writeRequest() != date || getSupportFragmentManager().isStateSaved()
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
              return;
            }
            if (isAt(R.id.dayEditFragment)) { // opened by hand during the lookup
              openRequestedEntry();
              return;
            }
            AppLock.clearWriteRequest();
            mNavController.navigate(R.id.dayEditFragment, target.editorArgs(), new NavOptions.Builder()
                .setEnterAnim(R.anim.nav_enter).setExitAnim(R.anim.nav_exit)
                .setPopEnterAnim(R.anim.nav_pop_enter).setPopExitAnim(R.anim.nav_pop_exit)
                .build());
          }

          @Override
          public void onError(@NonNull Exception e) {
            mOpeningRequest = false;
            AppLock.clearWriteRequest();
          }
        });
  }

  /** Leaves the editor, if it is open, without its question: {@code onStop} keeps the draft. */
  private void closeEditor() {
    Fragment editor = currentScreen();
    if (!isAt(R.id.dayEditFragment) || editor == null) return;
    mNavController.popBackStack();
    editor.getParentFragmentManager().executePendingTransactions();
  }

  /**
   * Privacy cover: hides the diary while the Activity is not visible (not for a rotation), so the
   * first frame drawn on return, before the lock screen covers it, shows no content.
   */
  @Override
  protected void onStop() {
    super.onStop();
    if (!isChangingConfigurations()) mContentRoot.setVisibility(View.INVISIBLE);
  }

  /**
   * Locks the diary now and shows the stealth lock screen on top (relock mode: the correct PIN
   * returns to the same screen; Back sends the app to the background).
   */
  void lockNow() {
    AppLock.lockNow();
    AutoBackupNotice.reset(this);
    mContentRoot.setVisibility(View.INVISIBLE);
    startActivity(LockScreenActivity.newRelockIntent(this));
    overridePendingTransition(0, 0);
  }

  /** "Lock now" from a screen hosted by {@code activity} (Settings). */
  static void lockNow(@NonNull Activity activity) {
    if (activity instanceof MainActivity) ((MainActivity) activity).lockNow();
  }

  private boolean isAtHome() {
    return isAt(R.id.monthFragment);
  }

  private boolean isAt(@IdRes int destinationId) {
    NavDestination current = mNavController == null ? null : mNavController.getCurrentDestination();
    return current != null && current.getId() == destinationId;
  }

  /** Shows the home header at home, also under a bottom sheet such as "New month". */
  private void updateHomeHeader(@NonNull NavController controller, @NonNull NavDestination destination) {
    NavDestination screen = destination;
    if (destination instanceof FloatingWindow) {
      NavBackStackEntry below = controller.getPreviousBackStackEntry();
      if (below != null) screen = below.getDestination();
    }
    mHomeHeader = screen.getId() == R.id.monthFragment;
    mSearchField.setVisibility(mHomeHeader ? View.VISIBLE : View.GONE);
    ActionBar bar = getSupportActionBar();
    if (bar != null) bar.setDisplayShowTitleEnabled(!mHomeHeader);
    invalidateOptionsMenu();
  }

  private void navigateFromHome(@NonNull NavDirections directions) {
    Fragment home = currentScreen();
    if (home != null) NavHelper.navigate(home, directions);
  }

  private static int countEntries(@Nullable List<FolderSummary> summaries) {
    if (summaries == null) return 0;
    int entries = 0;
    for (FolderSummary summary : summaries) entries += summary.entryCount;
    return entries;
  }

  /**
   * Shows the backup reminder on the home screen if one is due ({@link PrivacyPrefs}), the app is
   * unlocked and visible, and the diary has entries. At most once a day, and never while the
   * automatic backup is on, which only reports its own problems.
   */
  private void maybeShowBackupReminder() {
    if (mEntryCount <= 0 || AppLock.isLocked() || AppLock.writeRequest() != 0 || !isAtHome()
        || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)
        || mContentRoot.getVisibility() != View.VISIBLE) {
      return;
    }
    Fragment home = currentScreen();
    View parent = home == null ? null : home.getView();
    if (parent == null) return;
    if (AutoBackupNotice.show(this, home, parent, REMINDER_DURATION_MS)) return;
    PrivacyPrefs prefs = PrivacyPrefs.get(this);
    long now = System.currentTimeMillis();
    if (!prefs.shouldShowBackupReminder(now)) return;
    prefs.markBackupReminderShown(now);

    long days = prefs.daysSinceLastBackup(now);
    String text;
    if (days < 0) {
      text = getString(R.string.backup_reminder_never);
    } else {
      int n = (int) Math.min(days, Integer.MAX_VALUE);
      text = getResources().getQuantityString(R.plurals.backup_reminder_days, n, n);
    }
    NavHelper.snackbar(home, parent, text, REMINDER_DURATION_MS)
        .setAction(R.string.backup_reminder_action, v -> BackupFlows.startExport(this))
        .show();
  }

  /** @return the fragment of the current nav destination, or null. */
  @Nullable
  private Fragment currentScreen() {
    Fragment host = getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
    return host == null ? null : host.getChildFragmentManager().getPrimaryNavigationFragment();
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
