package io.github.satyanshs.digitaldiary;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.SavedStateHandle;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import androidx.navigation.NavDirections;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;
import java.util.UUID;

/**
 * Small navigation helpers shared by the screens of nav_graph.xml.
 *
 * <ul>
 *   <li>{@link #navigate}: navigates only if the current destination has the action, which
 *       ignores double taps and taps that arrive while a sheet or another screen is opening.</li>
 *   <li>{@link #postMessage} / {@link #showMessages}: a screen that closes itself (e.g. the
 *       editor after Save) leaves a short message ("Entry added") in the {@link SavedStateHandle}
 *       of the screen underneath, which shows it as a Snackbar once it is visible again.</li>
 *   <li>{@link #snackbar}: a Snackbar that is dismissed when the screen's view is destroyed, so
 *       one shown on the Activity's root (screens without their own CoordinatorLayout) does not
 *       linger over the next screen and its FAB.</li>
 *   <li>{@link #setTitle}: sets a toolbar title that depends on data (NavigationUI sets the static
 *       labels from nav_graph.xml).</li>
 * </ul>
 */
public final class NavHelper {

  /** SavedStateHandle key of a pending Snackbar message. */
  private static final String KEY_MESSAGE = "snackbar_message";

  private NavHelper() {}

  /**
   * Navigates with {@code directions} if the current destination has that action.
   *
   * @return true if it navigated
   */
  public static boolean navigate(@NonNull Fragment from, @NonNull NavDirections directions) {
    NavController navController = NavHostFragment.findNavController(from);
    NavDestination current = navController.getCurrentDestination();
    if (current == null || current.getAction(directions.getActionId()) == null) {
      return false;
    }
    navController.navigate(directions);
    return true;
  }

  /** Leaves {@code message} for the previous screen on the back stack (call before popping). */
  public static void postMessage(@NonNull Fragment from, @NonNull CharSequence message) {
    NavBackStackEntry previous = NavHostFragment.findNavController(from).getPreviousBackStackEntry();
    if (previous != null) {
      previous.getSavedStateHandle().set(KEY_MESSAGE, message.toString());
    }
  }

  /**
   * "Entry deleted · Undo" on the screen that is visible after the entry's screen was popped. Call it
   * right after popping.
   *
   * @param screens the FragmentManager of the screens ({@code getParentFragmentManager()})
   */
  public static void showEntryDeleted(@NonNull FragmentManager screens,
                                      @NonNull AppViewModel viewModel, @NonNull UUID entryId) {
    if (!screens.isStateSaved()) screens.executePendingTransactions();
    Fragment screen = screens.getPrimaryNavigationFragment();
    if (screen == null || screen.getView() == null) return;
    snackbar(screen, screen.requireView(), screen.getString(R.string.entry_deleted),
        Snackbar.LENGTH_LONG)
        .setAction(R.string.action_undo, v -> viewModel.restoreFromTrash(
            Collections.singletonList(entryId), DiaryRepository.ResultCallback.ignore()))
        .show();
  }

  /**
   * Shows messages left for {@code fragment} by {@link #postMessage} as Snackbars on
   * {@code snackbarParent} (a view inside the fragment; a CoordinatorLayout root moves the FAB out
   * of the way). Call from {@code onViewCreated}.
   */
  public static void showMessages(@NonNull Fragment fragment, @NonNull View snackbarParent) {
    NavBackStackEntry entry = NavHostFragment.findNavController(fragment).getCurrentBackStackEntry();
    if (entry == null) return;
    SavedStateHandle handle = entry.getSavedStateHandle();
    handle.<String>getLiveData(KEY_MESSAGE).observe(fragment.getViewLifecycleOwner(), message -> {
      if (message != null) {
        handle.remove(KEY_MESSAGE);
        snackbar(fragment, snackbarParent, message, Snackbar.LENGTH_SHORT).show();
      }
    });
  }

  /**
   * @return a Snackbar on {@code parent} (see {@link Snackbar#make}) that is dismissed when
   *         {@code fragment}'s view is destroyed. Call {@code show()} on it.
   */
  @NonNull
  public static Snackbar snackbar(@NonNull Fragment fragment, @NonNull View parent,
                                  @NonNull CharSequence text, int duration) {
    Snackbar snackbar = Snackbar.make(parent, text, duration);
    fragment.getViewLifecycleOwner().getLifecycle().addObserver(new DefaultLifecycleObserver() {
      @Override
      public void onDestroy(@NonNull LifecycleOwner owner) {
        snackbar.dismiss();
      }
    });
    return snackbar;
  }

  /** Sets the toolbar title of the host Activity (no-op in hosts without a support action bar). */
  public static void setTitle(@NonNull Fragment fragment, @Nullable CharSequence title) {
    FragmentActivity activity = fragment.getActivity();
    if (activity instanceof AppCompatActivity) {
      ActionBar actionBar = ((AppCompatActivity) activity).getSupportActionBar();
      if (actionBar != null) actionBar.setTitle(title);
    }
  }
}
