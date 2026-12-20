package io.github.satyanshs.digitaldiary;

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Arrays;

/**
 * Bottom sheet with a visible PIN keypad, opened through {@link PinFlows}:
 * <ul>
 *   <li>{@link #MODE_VERIFY}: "Enter your PIN". On success it either sends
 *       {@code {PinFlows.RESULT_OK: true}} to the request key given by
 *       {@link PinFlows#requirePin}, or (for {@link PinFlows#showChangeSecurityQuestion}) opens
 *       {@link SecurityQuestionSheet} in EDIT mode. Cancelling sends {@code false}.</li>
 *   <li>{@link #MODE_CHANGE}: current PIN (checked straight away, counts towards the lockout),
 *       new PIN, new PIN again, then {@link PinManager#changePin}.</li>
 * </ul>
 * Wrong PINs and lockouts are shown inline. Digits are held in the sheet's ViewModel (rotation
 * safe, never in saved state); after process death the sheet starts again from its first step.
 *
 * <p>Resetting a forgotten PIN is not done here but in {@link SecurityQuestionSheet} (RECOVER),
 * so the single-use reset token never leaves that sheet.
 */
public class PinSheet extends SecureBottomSheet {

  static final int MODE_VERIFY = 0;
  static final int MODE_CHANGE = 1;

  private static final String ARG_MODE = "mode";
  private static final String ARG_REQUEST_KEY = "requestKey";
  private static final String ARG_REASON = "reason";
  private static final String ARG_THEN_EDIT_QUESTION = "thenEditQuestion";

  private static final int STEP_CURRENT = 0;
  private static final int STEP_NEW = 1;
  private static final int STEP_CONFIRM = 2;

  private static final int OP_VERIFY = 1;
  private static final int OP_CHANGE = 2;

  /** Sheet state across rotations. */
  public static class Model extends SecureTaskViewModel {
    int step = STEP_CURRENT;
    final PinBuffer entry = new PinBuffer();
    @Nullable char[] currentPin;
    @Nullable char[] newPin;
    @Nullable CharSequence error;
    boolean resultDelivered;

    void verify(PinManager pm, char[] pin) {
      final char[] copy = pin.clone();
      if (!run(OP_VERIFY, () -> {
        try {
          return pm.verifyPin(copy);
        } finally {
          Arrays.fill(copy, '\0');
        }
      })) {
        Arrays.fill(copy, '\0');
      }
    }

    void change(PinManager pm) {
      if (currentPin == null || newPin == null) return;
      final char[] current = currentPin.clone();
      final char[] next = newPin.clone();
      if (!run(OP_CHANGE, () -> {
        try {
          return pm.changePin(current, next);
        } finally {
          Arrays.fill(current, '\0');
          Arrays.fill(next, '\0');
        }
      })) {
        Arrays.fill(current, '\0');
        Arrays.fill(next, '\0');
      }
    }

    void wipe() {
      entry.clear();
      if (currentPin != null) Arrays.fill(currentPin, '\0');
      if (newPin != null) Arrays.fill(newPin, '\0');
      currentPin = null;
      newPin = null;
    }

    @Override
    protected void onCleared() {
      wipe();
    }
  }

  private Model mModel;
  private PinManager mPinManager;
  private PinEntryViews mEntry;
  private LinearProgressIndicator mProgress;

  /** "Change PIN" sheet. */
  @NonNull
  static PinSheet newChange() {
    return create(MODE_CHANGE, null, null, false);
  }

  /** "Confirm with PIN" sheet that reports to {@code requestKey}. */
  @NonNull
  static PinSheet newVerify(@NonNull String requestKey, @NonNull CharSequence reason) {
    return create(MODE_VERIFY, requestKey, reason, false);
  }

  /** Verifies the PIN, then opens {@link SecurityQuestionSheet} in EDIT mode. */
  @NonNull
  static PinSheet newVerifyThenEditQuestion(@NonNull CharSequence reason) {
    return create(MODE_VERIFY, null, reason, true);
  }

  private static PinSheet create(int mode, @Nullable String requestKey, @Nullable CharSequence reason,
                                 boolean thenEditQuestion) {
    Bundle args = new Bundle();
    args.putInt(ARG_MODE, mode);
    args.putString(ARG_REQUEST_KEY, requestKey);
    args.putCharSequence(ARG_REASON, reason);
    args.putBoolean(ARG_THEN_EDIT_QUESTION, thenEditQuestion);
    PinSheet sheet = new PinSheet();
    sheet.setArguments(args);
    return sheet;
  }

  private int mode() {
    return requireArguments().getInt(ARG_MODE);
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_pin, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mPinManager = PinManager.get(requireContext());
    mModel = new ViewModelProvider(this).get(Model.class);
    mEntry = new PinEntryViews(view.findViewById(R.id.pin_sheet_entry), mModel.entry, this::onSubmit);
    mProgress = view.findViewById(R.id.pin_sheet_progress);
    view.findViewById(R.id.pin_sheet_cancel).setOnClickListener(v -> {
      deliver(false);
      dismiss();
    });

    mModel.getBusy().observe(getViewLifecycleOwner(), busy -> {
      boolean b = Boolean.TRUE.equals(busy);
      mProgress.setVisibility(b ? View.VISIBLE : View.INVISIBLE);
      mEntry.pad.setEnabled(!b);
    });
    mModel.getOutcome().observe(getViewLifecycleOwner(), this::onOutcome);
    render();
    if (mModel.error == null) showLockoutIfAny();
  }

  private void render() {
    if (mode() == MODE_VERIFY) {
      CharSequence reason = requireArguments().getCharSequence(ARG_REASON);
      mEntry.setTexts(R.string.security_verify_pin_title, reason);
    } else {
      int title;
      switch (mModel.step) {
        case STEP_NEW:
          title = R.string.security_enter_new_pin;
          break;
        case STEP_CONFIRM:
          title = R.string.security_confirm_new_pin;
          break;
        case STEP_CURRENT:
        default:
          title = R.string.security_enter_current_pin;
          break;
      }
      mEntry.setTexts(title, mModel.step == STEP_NEW
          ? getString(R.string.security_setup_choose_rules) : null);
    }
    mEntry.error.setText(mModel.error);
    mEntry.refreshDots();
  }

  private void showLockoutIfAny() {
    if (mode() == MODE_CHANGE && mModel.step != STEP_CURRENT) return;
    long wait = mPinManager.getPinLockoutMs();
    if (wait > 0) setError(lockedText(wait), false);
  }

  private CharSequence lockedText(long waitMs) {
    return getString(R.string.security_pin_locked_inline, SecurityText.duration(getResources(), waitMs));
  }

  private void setError(@Nullable CharSequence error, boolean shake) {
    mModel.error = error;
    if (shake) {
      mEntry.showError(error);
    } else {
      mEntry.error.setText(error);
    }
  }

  /** Check key pressed with at least one digit. */
  private void onSubmit() {
    if (mModel.isBusy()) return;
    char[] typed = mModel.entry.take();
    try {
      if (mode() == MODE_VERIFY || mModel.step == STEP_CURRENT) {
        if (mode() == MODE_CHANGE) {
          if (mModel.currentPin != null) Arrays.fill(mModel.currentPin, '\0');
          mModel.currentPin = typed.clone();
        }
        mModel.verify(mPinManager, typed);
      } else if (mModel.step == STEP_NEW) {
        PinRules.Problem problem = PinRules.check(typed);
        if (problem != PinRules.Problem.OK) {
          setError(getString(SecurityText.pinProblem(problem)), true);
          return;
        }
        if (mModel.newPin != null) Arrays.fill(mModel.newPin, '\0');
        mModel.newPin = typed.clone();
        mModel.error = null;
        mModel.step = STEP_CONFIRM;
        render();
      } else if (mModel.step == STEP_CONFIRM) {
        if (!CredentialHasher.constantTimeEquals(typed, mModel.newPin)) {
          if (mModel.newPin != null) Arrays.fill(mModel.newPin, '\0');
          mModel.newPin = null;
          mModel.step = STEP_NEW;
          render();
          setError(getString(R.string.security_pin_mismatch), true);
          return;
        }
        mModel.change(mPinManager);
      }
    } finally {
      Arrays.fill(typed, '\0');
      mEntry.refreshDots();
    }
  }

  private void onOutcome(@Nullable SecureTaskViewModel.Outcome outcome) {
    if (outcome == null) return;
    mModel.consumeOutcome();
    if (!(outcome.value instanceof PinManager.Result)) {
      setError(getString(R.string.security_save_failed), true);
      return;
    }
    PinManager.Result result = (PinManager.Result) outcome.value;
    if (!result.isOk()) {
      // Wrong current PIN (or locked out): stay on / return to the first step.
      if (mode() == MODE_CHANGE) {
        mModel.wipe();
        mModel.step = STEP_CURRENT;
        render();
      }
      boolean locked = result.status == PinManager.Result.Status.LOCKED_OUT || result.waitMs > 0;
      setError(locked ? lockedText(result.waitMs) : getString(R.string.security_incorrect_pin), true);
      return;
    }
    mModel.error = null;
    if (outcome.op == OP_VERIFY && mode() == MODE_CHANGE) {
      mModel.step = STEP_NEW;
      render();
    } else if (outcome.op == OP_VERIFY) {
      if (requireArguments().getBoolean(ARG_THEN_EDIT_QUESTION)) {
        mModel.resultDelivered = true;
        if (!getParentFragmentManager().isStateSaved()) {
          SecurityQuestionSheet.newEdit().show(getParentFragmentManager(), SecurityQuestionSheet.TAG_EDIT);
        }
      } else {
        deliver(true);
      }
      dismissAllowingStateLoss();
    } else if (outcome.op == OP_CHANGE) {
      mModel.wipe();
      SecurityText.toast(requireContext(), R.string.security_pin_changed);
      dismissAllowingStateLoss();
    }
  }

  @Override
  public void onCancel(@NonNull DialogInterface dialog) {
    super.onCancel(dialog);
    deliver(false); // Back or a tap outside
  }

  /** Sends the requirePin result once (VERIFY mode with a request key only). */
  private void deliver(boolean ok) {
    if (mModel == null || mModel.resultDelivered) return;
    mModel.resultDelivered = true;
    String key = requireArguments().getString(ARG_REQUEST_KEY);
    if (key == null) return;
    Bundle result = new Bundle();
    result.putBoolean(PinFlows.RESULT_OK, ok);
    getParentFragmentManager().setFragmentResult(key, result);
  }
}
