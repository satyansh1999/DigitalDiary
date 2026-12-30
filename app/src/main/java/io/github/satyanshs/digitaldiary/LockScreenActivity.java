package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import java.util.Arrays;

/**
 * The "stealth" lock screen that must be passed before the diary ({@link MainActivity}) is
 * shown: an all-black screen with invisible tap zones ({@link PinPadView#MODE_STEALTH}; layout
 * in {@code activity_lock_screen.xml}). The user taps their PIN on the zones for digits 1-6, then
 * taps the middle strip. Nothing on screen reacts, except a toast after the check.
 *
 * <p>Modes:
 * <ul>
 *   <li><b>Launch mode</b> (default): this is the launcher Activity. On success it starts
 *       {@link MainActivity} in a fresh task (so Back does not return here). If no PIN has been
 *       set up yet (first run) it hands over to {@link PinSetupActivity} instead.</li>
 *   <li><b>Relock mode</b> ({@link #EXTRA_RELOCK} = true, see {@link #newRelockIntent}):
 *       started by {@link MainActivity#onStart()} on top of the diary when {@link AppLock} says
 *       the app is locked, or opened from the launcher on top of a diary task that is still running
 *       (not the task root). On success it just finishes, returning the user to the screen they
 *       were on. Back sends the whole task to the background instead of revealing the diary.</li>
 * </ul>
 *
 * <p>From the writing reminder ({@link #EXTRA_WRITE_TODAY}, either mode): the tap is remembered in
 * {@link AppLock#requestWrite}, and after the PIN {@link MainActivity} comes to the front and
 * opens today's entry. If the diary is open and unlocked, that happens at once, without a PIN.
 *
 * <p>Checking: the PIN is verified by {@link PinManager#verifyPin} on {@link SecurityExecutor}
 * (input is ignored while a check is running). A wrong PIN shows "Incorrect PIN"; from the second
 * wrong PIN in a row it also hints at the forgot-PIN gesture. When a lockout starts (or the user
 * tries during one), the screen shows "Too many attempts. Try again in N" with the same hint and
 * leaves: in launch mode it closes the task ({@code finishAffinity()}); in relock mode it only
 * sends the task to the background ({@code moveTaskToBack}), so the {@link MainActivity}
 * underneath, and an entry being written in it, survive (v5.0, bug B1). Either way this screen
 * stays in charge: the lockout is persisted, so relaunching or returning does not help. Tapping
 * the strip with no digits typed does nothing.
 *
 * <p>The launcher starts this Activity through one of the {@code <activity-alias>} entries of
 * {@link LauncherAliases} (disguised icon and name); the task's Recents label follows the alias.
 *
 * <p>Forgot PIN: holding the middle strip for {@link PinPadView#HOLD_TO_RECOVER_MS} with no
 * digits typed opens a dark {@link SecurityQuestionSheet} in RECOVER mode. When it has set a new
 * PIN it sends {@link #REQUEST_RECOVERED} and this screen unlocks.
 *
 * <p>The window is {@code FLAG_SECURE}. Typed digits live in a ViewModel ({@link Model}) as a
 * {@link PinBuffer}, are wiped after each check and when the screen stops, and are never saved
 * to a Bundle.
 */
public class LockScreenActivity extends AppCompatActivity {
  /**
   * Intent extra (boolean). True when started by {@link MainActivity} to re-lock an already
   * running diary; false/absent for a normal launch from the home screen.
   */
  static final String EXTRA_RELOCK = "io.github.satyanshs.digitaldiary.EXTRA_RELOCK";

  /** Intent extra (boolean). True when the writing reminder was tapped: open today's entry. */
  static final String EXTRA_WRITE_TODAY = "io.github.satyanshs.digitaldiary.EXTRA_WRITE_TODAY";

  /** FragmentResult key sent by {@link SecurityQuestionSheet} after a successful PIN reset. */
  static final String REQUEST_RECOVERED = "io.github.satyanshs.digitaldiary.lock.RECOVERED";

  private static final String TAG_RECOVER = "lock.recover";
  /** From this many wrong PINs in a row, "Incorrect PIN" also mentions the forgot-PIN gesture. */
  private static final int FORGOT_HINT_AFTER_FAILURES = 2;
  private static final int OP_VERIFY = 1;

  /** Holds the typed digits and the running check across rotations. */
  public static class Model extends SecureTaskViewModel {
    final PinBuffer buffer = new PinBuffer();

    void verify(@NonNull PinManager pinManager) {
      final char[] pin = buffer.take();
      boolean started = run(OP_VERIFY, () -> {
        try {
          return pinManager.verifyPin(pin);
        } finally {
          Arrays.fill(pin, '\0');
        }
      });
      if (!started) Arrays.fill(pin, '\0');
    }

    @Override
    protected void onCleared() {
      buffer.clear();
    }
  }

  /** True in relock mode (see {@link #EXTRA_RELOCK}). */
  private boolean mRelock;
  private PinManager mPinManager;
  private Model mModel;

  /** @return an Intent that shows the lock screen on top of the running diary (relock mode). */
  static Intent newRelockIntent(Context context) {
    return new Intent(context, LockScreenActivity.class).putExtra(EXTRA_RELOCK, true);
  }

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    SecureWindows.apply(getWindow());
    mPinManager = PinManager.get(this);
    // Also relock mode when the launcher icon is tapped while the diary task is still alive: the
    // launcher then puts this Activity on top of the existing MainActivity instead of starting a
    // new task, and finishing returns the user to where they were.
    mRelock = getIntent().getBooleanExtra(EXTRA_RELOCK, false) || !isTaskRoot();

    if (!mPinManager.isPinSet()) {
      // First run (no PIN record at all). A record that exists but is unreadable never gets
      // here: it fails verification and the user resets it with the security question.
      Intent setup = new Intent(this, PinSetupActivity.class)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
      startActivity(setup);
      finish();
      overridePendingTransition(0, 0);
      return;
    }

    // Not when recreated (the request is still in AppLock, or has expired with it).
    if (savedInstanceState == null && takeWriteRequest(getIntent())) return;

    setContentView(R.layout.activity_lock_screen);
    LauncherAliases.applyTaskDescription(this);
    getWindow().setStatusBarColor(Color.BLACK);
    getWindow().setNavigationBarColor(Color.BLACK);

    if (mRelock) {
      // MainActivity is directly underneath; finishing this Activity would show it.
      getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
        @Override
        public void handleOnBackPressed() {
          moveTaskToBack(true);
        }
      });
    }

    mModel = new ViewModelProvider(this).get(Model.class);
    mModel.getOutcome().observe(this, this::onOutcome);

    PinPadView pad = findViewById(R.id.lock_pad);
    pad.setMode(PinPadView.MODE_STEALTH);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      // After a key event (hardware keyboard, D-pad, adb) the focused pad would get the system's
      // grey focus highlight, which is visible on the black screen.
      pad.setDefaultFocusHighlightEnabled(false);
    }
    pad.setListener(new PinPadView.Listener() {
      @Override
      public void onDigit(char digit) {
        if (!mModel.isBusy()) mModel.buffer.append(digit);
      }

      @Override
      public void onCheck() {
        if (mModel.isBusy() || mModel.buffer.isEmpty()) return;
        mModel.verify(mPinManager);
      }

      @Override
      public void onCheckHeld() {
        if (mModel.isBusy() || !mModel.buffer.isEmpty()) return;
        showRecoverSheet();
      }
    });

    getSupportFragmentManager().setFragmentResultListener(REQUEST_RECOVERED, this,
        (requestKey, result) -> onUnlocked());
  }

  /** The reminder was tapped while this screen was on top. */
  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    if (mModel != null) takeWriteRequest(intent);
  }

  /**
   * Remembers a tap on the reminder; opening the app again from Recents is not a new tap.
   *
   * @return true if the diary was unlocked, so it has been opened and this screen is closing
   */
  private boolean takeWriteRequest(@NonNull Intent intent) {
    if (!intent.getBooleanExtra(EXTRA_WRITE_TODAY, false)
        || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) {
      return false;
    }
    AppLock.requestWrite(Days.today());
    if (AppLock.writeRequest() == 0) return false; // locked: after the PIN
    openDiary();
    overridePendingTransition(0, 0);
    return true;
  }

  @Override
  protected void onStop() {
    super.onStop();
    // Half-typed digits are not kept while the screen is away (but survive a rotation).
    if (mModel != null && !isChangingConfigurations()) mModel.buffer.clear();
  }

  private void showRecoverSheet() {
    FragmentManager fm = getSupportFragmentManager();
    if (fm.isStateSaved() || fm.findFragmentByTag(TAG_RECOVER) != null) return;
    SecurityQuestionSheet.newRecover().show(fm, TAG_RECOVER);
  }

  private void onOutcome(@Nullable SecureTaskViewModel.Outcome outcome) {
    if (outcome == null || outcome.op != OP_VERIFY) return;
    mModel.consumeOutcome();
    if (!(outcome.value instanceof PinManager.Result)) {
      // Storage failure (could not record the attempt): treat as a failed check.
      SecurityText.toast(this, R.string.security_incorrect_pin);
      return;
    }
    PinManager.Result result = (PinManager.Result) outcome.value;
    switch (result.status) {
      case OK:
        onUnlocked();
        break;
      case WRONG:
        if (result.waitMs > 0) {
          lockOut(result.waitMs);
        } else if (mPinManager.getPinFailures() >= FORGOT_HINT_AFTER_FAILURES) {
          // Someone who keeps getting it wrong is probably the owner who forgot the PIN, so
          // remind them of the hidden recovery gesture. The first miss stays a plain message.
          SecurityText.longToast(this, getString(R.string.security_incorrect_pin_hint));
        } else {
          SecurityText.toast(this, R.string.security_incorrect_pin);
        }
        break;
      case LOCKED_OUT:
        lockOut(result.waitMs);
        break;
    }
  }

  /**
   * Shows the wait plus the forgot-PIN hint and leaves (the app stays locked; the wait is
   * persisted). The recovery gesture still works during the wait, so the hint is always shown.
   *
   * <p>Relock mode only moves the task to the background: finishing it would destroy
   * {@link MainActivity} and any unsaved text in the editor underneath. This screen stays on top
   * of the task, so returning to the app shows it again. Launch mode has nothing underneath and
   * closes the task as before.
   */
  private void lockOut(long waitMs) {
    SecurityText.longToast(this, getString(R.string.security_too_many_attempts_hint,
        SecurityText.duration(getResources(), waitMs)));
    if (mRelock) {
      moveTaskToBack(true);
    } else {
      finishAffinity();
    }
  }

  private void onUnlocked() {
    AppLock.markUnlocked();
    SecurityText.toast(this, R.string.security_welcome_back);
    openDiary();
    overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
  }

  private void openDiary() {
    if (mRelock) {
      // The diary is already running underneath: just uncover it. For the reminder also close
      // what may lie in between, such as another app's file picker.
      if (AppLock.writeRequest() != 0) {
        startActivity(new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
      }
      finish();
    } else {
      Intent intent = new Intent(this, MainActivity.class);
      // NEW_TASK | CLEAR_TASK: replace this task with MainActivity so Back exits the app
      // instead of returning to the lock screen.
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
      startActivity(intent);
    }
  }
}
