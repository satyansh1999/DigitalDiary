package io.github.satyanshs.digitaldiary;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Arrays;

/**
 * First-run setup, shown by {@link LockScreenActivity} when no PIN exists yet:
 * <ol>
 *   <li><b>Welcome</b>: explains the black lock screen, with a diagram of its zones.</li>
 *   <li><b>Choose PIN</b> on a visible keypad (rules: {@link PinRules}).</li>
 *   <li><b>Confirm PIN</b>; a mismatch goes back to step 2.</li>
 *   <li><b>Practice</b> (skippable): the outlined lock screen ({@link PinPadView#MODE_PRACTICE}).</li>
 *   <li><b>Security question</b> and answer; "Save" stores everything with
 *       {@link PinManager#setInitialCredentials}.</li>
 *   <li><b>Done</b>: how to unlock and how to reset; "Open my diary" unlocks ({@link AppLock})
 *       and starts {@link MainActivity} in a fresh task.</li>
 * </ol>
 *
 * <p>If a PIN already exists when this screen is created (e.g. after process death on the Done
 * step), it goes straight to {@link LockScreenActivity}: setup can never replace an existing PIN.
 *
 * <p>Typed PIN digits are kept as {@code char[]} in the {@link Model} ViewModel (survives
 * rotation, not process death) and wiped when no longer needed; they are never put in a Bundle.
 *
 * <p>The app theme may or may not have an action bar, so this screen removes it in code.
 */
public class PinSetupActivity extends AppCompatActivity {

  static final int STEP_WELCOME = 0;
  static final int STEP_CHOOSE = 1;
  static final int STEP_CONFIRM = 2;
  static final int STEP_PRACTICE = 3;
  static final int STEP_QUESTION = 4;
  static final int STEP_DONE = 5;

  private static final int OP_SAVE = 1;

  /** Setup state that must survive rotation. Secrets are wiped in {@link #onCleared()}. */
  public static class Model extends SecureTaskViewModel {
    int step = STEP_WELCOME;
    /** Digits typed on the current PIN pad (choose, confirm or practice). */
    final PinBuffer entry = new PinBuffer();
    /** The PIN chosen in step 2, once valid. */
    @Nullable char[] chosenPin;
    /** Error shown on the PIN step (not secret). */
    @Nullable CharSequence pinError;
    boolean practiceSucceeded;
    /** True once credentials were stored by this screen. */
    boolean saved;

    void clearChosenPin() {
      if (chosenPin != null) Arrays.fill(chosenPin, '\0');
      chosenPin = null;
    }

    void save(@NonNull PinManager pinManager, @NonNull String question, @NonNull char[] answer) {
      if (chosenPin == null) {
        Arrays.fill(answer, '\0');
        return;
      }
      final char[] pin = chosenPin.clone();
      boolean started = run(OP_SAVE, () -> {
        try {
          pinManager.setInitialCredentials(pin, question, answer);
          return Boolean.TRUE;
        } finally {
          Arrays.fill(pin, '\0');
          Arrays.fill(answer, '\0');
        }
      });
      if (!started) {
        Arrays.fill(pin, '\0');
        Arrays.fill(answer, '\0');
      }
    }

    @Override
    protected void onCleared() {
      entry.clear();
      clearChosenPin();
    }
  }

  private Model mModel;
  private PinManager mPinManager;

  private View mStepWelcome;
  private View mStepPin;
  private View mStepPractice;
  private View mStepQuestion;
  private View mStepDone;
  private PinEntryViews mPinEntry;
  private PinPadView mPracticePad;
  private TextView mPracticeFeedback;
  private QuestionForm mQuestionForm;
  private Button mBack;
  private Button mNext;
  private LinearProgressIndicator mStepProgress;
  private LinearProgressIndicator mBusy;
  private OnBackPressedCallback mBackCallback;

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    // Must happen before setContentView; harmless if the theme has no action bar.
    supportRequestWindowFeature(Window.FEATURE_NO_TITLE);
    SecureWindows.apply(getWindow());
    mPinManager = PinManager.get(this);
    mModel = new ViewModelProvider(this).get(Model.class);

    if (mPinManager.isPinSet() && !mModel.saved) {
      startActivity(new Intent(this, LockScreenActivity.class));
      finish();
      return;
    }

    setContentView(R.layout.activity_pin_setup);
    if (getSupportActionBar() != null) getSupportActionBar().hide();

    mStepWelcome = findViewById(R.id.setup_step_welcome);
    mStepPin = findViewById(R.id.setup_step_pin);
    mStepPractice = findViewById(R.id.setup_step_practice);
    mStepQuestion = findViewById(R.id.setup_step_question);
    mStepDone = findViewById(R.id.setup_step_done);
    mBack = findViewById(R.id.setup_back);
    mNext = findViewById(R.id.setup_next);
    SecurityText.ensureReadable(mNext);
    mStepProgress = findViewById(R.id.setup_step_progress);
    mBusy = findViewById(R.id.setup_busy);

    setUpDiagram(findViewById(R.id.setup_welcome_diagram));
    setUpDiagram(findViewById(R.id.setup_done_diagram));

    mPinEntry = new PinEntryViews(findViewById(R.id.setup_pin_entry), mModel.entry, this::onPinSubmitted);

    mPracticePad = findViewById(R.id.practice_pad);
    mPracticeFeedback = findViewById(R.id.practice_feedback);
    mPracticePad.setMode(PinPadView.MODE_PRACTICE);
    mPracticePad.setListener(new PinPadView.Listener() {
      @Override
      public void onDigit(char digit) {
        mModel.entry.append(digit);
      }

      @Override
      public void onCheck() {
        onPracticeCheck();
      }
    });

    mQuestionForm = new QuestionForm(findViewById(R.id.setup_question_form));

    mBack.setOnClickListener(v -> goBack());
    mNext.setOnClickListener(v -> goNext());
    mBackCallback = new OnBackPressedCallback(false) {
      @Override
      public void handleOnBackPressed() {
        goBack();
      }
    };
    getOnBackPressedDispatcher().addCallback(this, mBackCallback);

    mModel.getBusy().observe(this, busy -> {
      boolean b = Boolean.TRUE.equals(busy);
      mBusy.setVisibility(b ? View.VISIBLE : View.INVISIBLE);
      mNext.setEnabled(!b);
      mBack.setEnabled(!b);
      mQuestionForm.setEnabled(!b);
    });
    mModel.getOutcome().observe(this, this::onOutcome);

    showStep(mModel.step);
  }

  private static void setUpDiagram(View diagramRoot) {
    PinPadView pad = diagramRoot.findViewById(R.id.zone_diagram_pad);
    pad.setMode(PinPadView.MODE_PRACTICE);
    pad.setInteractive(false);
  }

  // --- Steps -----------------------------------------------------------------------------------

  private void showStep(int step) {
    mModel.step = step;
    mStepWelcome.setVisibility(step == STEP_WELCOME ? View.VISIBLE : View.GONE);
    mStepPin.setVisibility(step == STEP_CHOOSE || step == STEP_CONFIRM ? View.VISIBLE : View.GONE);
    mStepPractice.setVisibility(step == STEP_PRACTICE ? View.VISIBLE : View.GONE);
    mStepQuestion.setVisibility(step == STEP_QUESTION ? View.VISIBLE : View.GONE);
    mStepDone.setVisibility(step == STEP_DONE ? View.VISIBLE : View.GONE);
    mStepProgress.setProgressCompat(step, true);

    mBack.setVisibility(step == STEP_WELCOME || step == STEP_DONE ? View.INVISIBLE : View.VISIBLE);
    mBackCallback.setEnabled(step != STEP_WELCOME && step != STEP_DONE);

    switch (step) {
      case STEP_CHOOSE:
        mPinEntry.setTexts(R.string.security_setup_choose_title,
            getString(R.string.security_setup_choose_rules));
        mPinEntry.error.setText(mModel.pinError);
        mPinEntry.refreshDots();
        mNext.setText(R.string.security_action_next);
        break;
      case STEP_CONFIRM:
        mPinEntry.setTexts(R.string.security_setup_confirm_title,
            getString(R.string.security_setup_confirm_body));
        mPinEntry.error.setText(mModel.pinError);
        mPinEntry.refreshDots();
        mNext.setText(R.string.security_action_next);
        break;
      case STEP_PRACTICE:
        mPracticeFeedback.setText(mModel.practiceSucceeded
            ? getString(R.string.security_setup_practice_success) : null);
        mNext.setText(mModel.practiceSucceeded
            ? R.string.security_action_continue : R.string.security_action_skip);
        break;
      case STEP_QUESTION:
        mNext.setText(R.string.security_action_save);
        break;
      case STEP_DONE:
        mNext.setText(R.string.security_action_open_diary);
        break;
      case STEP_WELCOME:
      default:
        mNext.setText(R.string.security_action_next);
        break;
    }
  }

  private void goNext() {
    if (mModel.isBusy()) return;
    switch (mModel.step) {
      case STEP_WELCOME:
        showStep(STEP_CHOOSE);
        break;
      case STEP_CHOOSE:
      case STEP_CONFIRM:
        onPinSubmitted();
        break;
      case STEP_PRACTICE:
        mModel.entry.clear();
        showStep(STEP_QUESTION);
        break;
      case STEP_QUESTION:
        saveCredentials();
        break;
      case STEP_DONE:
        openDiary();
        break;
    }
  }

  private void goBack() {
    if (mModel.isBusy()) return;
    mModel.entry.clear();
    mModel.pinError = null;
    switch (mModel.step) {
      case STEP_CHOOSE:
        mModel.clearChosenPin();
        showStep(STEP_WELCOME);
        break;
      case STEP_CONFIRM:
        mModel.clearChosenPin();
        showStep(STEP_CHOOSE);
        break;
      case STEP_PRACTICE:
        // Back to choosing: the confirmed PIN is discarded and must be entered twice again.
        mModel.clearChosenPin();
        mModel.practiceSucceeded = false;
        showStep(STEP_CHOOSE);
        break;
      case STEP_QUESTION:
        showStep(STEP_PRACTICE);
        break;
      default:
        break;
    }
  }

  /** Check key (or Next) on the choose / confirm steps. */
  private void onPinSubmitted() {
    char[] typed = mModel.entry.take();
    try {
      if (mModel.step == STEP_CHOOSE) {
        PinRules.Problem problem = PinRules.check(typed);
        if (problem != PinRules.Problem.OK) {
          setPinError(getString(SecurityText.pinProblem(problem)));
          return;
        }
        mModel.clearChosenPin();
        mModel.chosenPin = typed.clone();
        mModel.pinError = null;
        showStep(STEP_CONFIRM);
      } else if (mModel.step == STEP_CONFIRM) {
        if (CredentialHasher.constantTimeEquals(typed, mModel.chosenPin)) {
          mModel.pinError = null;
          showStep(STEP_PRACTICE);
        } else {
          mModel.clearChosenPin();
          showStep(STEP_CHOOSE);
          setPinError(getString(R.string.security_pin_mismatch));
        }
      }
    } finally {
      Arrays.fill(typed, '\0');
      mPinEntry.refreshDots();
    }
  }

  private void setPinError(CharSequence error) {
    mModel.pinError = error;
    mPinEntry.showError(error);
  }

  private void onPracticeCheck() {
    char[] typed = mModel.entry.take();
    boolean match = CredentialHasher.constantTimeEquals(typed, mModel.chosenPin);
    Arrays.fill(typed, '\0');
    if (match) {
      mModel.practiceSucceeded = true;
      mPracticeFeedback.setText(R.string.security_setup_practice_success);
      mNext.setText(R.string.security_action_continue);
    } else {
      mPracticeFeedback.setText(R.string.security_setup_practice_wrong);
    }
  }

  private void saveCredentials() {
    String question = mQuestionForm.readQuestion();
    char[] answer = mQuestionForm.readAnswer();
    if (question == null || answer == null) {
      if (answer != null) Arrays.fill(answer, '\0');
      return;
    }
    mModel.save(mPinManager, question, answer);
  }

  private void onOutcome(@Nullable SecureTaskViewModel.Outcome outcome) {
    if (outcome == null || outcome.op != OP_SAVE) return;
    mModel.consumeOutcome();
    if (outcome.error != null) {
      SecurityText.toast(this, R.string.security_save_failed);
      return;
    }
    mModel.saved = true;
    mModel.clearChosenPin();
    mQuestionForm.clearAnswer();
    showStep(STEP_DONE);
  }

  private void openDiary() {
    AppLock.markUnlocked();
    Intent intent = new Intent(this, MainActivity.class)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    startActivity(intent);
    overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
  }
}
