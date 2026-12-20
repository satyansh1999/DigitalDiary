package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.text.Editable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Arrays;

/**
 * Security-question bottom sheet.
 *
 * <ul>
 *   <li><b>EDIT</b> ({@link #newEdit()}): pick a new question and answer, saved with
 *       {@link PinManager#changeSecurityQuestion}. Only opened by {@link PinSheet} after the PIN
 *       was verified ({@link PinFlows#showChangeSecurityQuestion}).</li>
 *   <li><b>RECOVER</b> ({@link #newRecover()}, "forgot PIN", from the lock screen; dark theme):
 *       shows the stored question; a correct answer ({@link PinManager#verifySecurityAnswer},
 *       with its own stricter lockout) yields a single-use reset token kept in this sheet's
 *       ViewModel; then a new PIN is entered twice and stored with {@link PinManager#resetPin}.
 *       Finally {@link LockScreenActivity#REQUEST_RECOVERED} is sent and the lock screen
 *       unlocks.</li>
 * </ul>
 * After process death the token and typed digits are gone and the sheet starts from the
 * question again.
 */
public class SecurityQuestionSheet extends SecureBottomSheet {

  static final String TAG_EDIT = "security.question.edit";

  private static final String ARG_RECOVER = "recover";

  private static final int STEP_ANSWER = 0;
  private static final int STEP_NEW_PIN = 1;
  private static final int STEP_CONFIRM_PIN = 2;

  private static final int OP_SAVE_QUESTION = 1;
  private static final int OP_CHECK_ANSWER = 2;
  private static final int OP_RESET = 3;

  /** Sheet state across rotations; the reset token and PIN digits never leave memory. */
  public static class Model extends SecureTaskViewModel {
    int step = STEP_ANSWER;
    final PinBuffer entry = new PinBuffer();
    @Nullable PinManager.ResetToken token;
    @Nullable char[] newPin;
    @Nullable CharSequence error;
    boolean answerLocked;

    void clearNewPin() {
      if (newPin != null) Arrays.fill(newPin, '\0');
      newPin = null;
    }

    @Override
    protected void onCleared() {
      entry.clear();
      clearNewPin();
      token = null;
    }
  }

  private Model mModel;
  private PinManager mPinManager;
  private boolean mRecover;

  private View mQuestionPart;
  private TextView mTitle;
  private TextView mBody;
  private TextView mQuestionText;
  private TextInputLayout mAnswerLayout;
  private EditText mAnswer;
  private View mFormRoot;
  private QuestionForm mForm;
  private View mPinPart;
  private PinEntryViews mPinEntry;
  private LinearProgressIndicator mProgress;
  private Button mPrimary;

  @NonNull
  static SecurityQuestionSheet newEdit() {
    return create(false);
  }

  @NonNull
  static SecurityQuestionSheet newRecover() {
    return create(true);
  }

  private static SecurityQuestionSheet create(boolean recover) {
    Bundle args = new Bundle();
    args.putBoolean(ARG_RECOVER, recover);
    SecurityQuestionSheet sheet = new SecurityQuestionSheet();
    sheet.setArguments(args);
    return sheet;
  }

  @Override
  protected boolean useDarkTheme() {
    return requireArguments().getBoolean(ARG_RECOVER);
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_security_question, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mRecover = requireArguments().getBoolean(ARG_RECOVER);
    mPinManager = PinManager.get(requireContext());
    mModel = new ViewModelProvider(this).get(Model.class);

    mQuestionPart = view.findViewById(R.id.sq_question_part);
    mTitle = view.findViewById(R.id.sq_title);
    mBody = view.findViewById(R.id.sq_body);
    mQuestionText = view.findViewById(R.id.sq_question_text);
    mAnswerLayout = view.findViewById(R.id.sq_answer_layout);
    mAnswer = view.findViewById(R.id.sq_answer);
    mFormRoot = view.findViewById(R.id.sq_form);
    mPinPart = view.findViewById(R.id.sq_pin_entry);
    mProgress = view.findViewById(R.id.sq_progress);
    mPrimary = view.findViewById(R.id.sq_primary);
    SecurityText.ensureReadable(mPrimary);
    view.findViewById(R.id.sq_cancel).setOnClickListener(v -> dismiss());

    if (mRecover) {
      mFormRoot.setVisibility(View.GONE);
      mPinEntry = new PinEntryViews(mPinPart, mModel.entry, this::onPinSubmitted);
      mAnswer.setOnEditorActionListener((v, actionId, event) -> {
        if (actionId == EditorInfo.IME_ACTION_DONE) {
          checkAnswer();
          return true;
        }
        return false;
      });
    } else {
      mQuestionText.setVisibility(View.GONE);
      mAnswerLayout.setVisibility(View.GONE);
      mForm = new QuestionForm(mFormRoot);
      if (savedInstanceState == null) mForm.prefill(mPinManager.getSecurityQuestion());
    }
    mPrimary.setOnClickListener(v -> onPrimary());

    mModel.getBusy().observe(getViewLifecycleOwner(), busy -> {
      boolean b = Boolean.TRUE.equals(busy);
      mProgress.setVisibility(b ? View.VISIBLE : View.INVISIBLE);
      updateEnabled(b);
    });
    mModel.getOutcome().observe(getViewLifecycleOwner(), this::onOutcome);
    render();
  }

  private void render() {
    if (!mRecover) {
      mTitle.setText(R.string.security_change_question_title);
      mBody.setText(R.string.security_setup_question_body);
      mPrimary.setText(R.string.security_action_save);
      return;
    }
    boolean answering = mModel.step == STEP_ANSWER;
    mQuestionPart.setVisibility(answering ? View.VISIBLE : View.GONE);
    mPinPart.setVisibility(answering ? View.GONE : View.VISIBLE);
    mPrimary.setVisibility(answering ? View.VISIBLE : View.GONE);
    if (answering) {
      String question = mPinManager.getSecurityQuestion();
      mTitle.setText(R.string.security_recover_title);
      if (question == null) {
        mBody.setText(R.string.security_recover_no_question);
        mQuestionText.setVisibility(View.GONE);
        mAnswerLayout.setVisibility(View.GONE);
        mPrimary.setVisibility(View.GONE);
        return;
      }
      mBody.setText(R.string.security_recover_body);
      mQuestionText.setText(question);
      mPrimary.setText(R.string.security_recover_check);
      long wait = mPinManager.getAnswerLockoutMs();
      if (wait > 0) {
        mModel.answerLocked = true;
        mModel.error = getString(R.string.security_recover_locked,
            SecurityText.duration(getResources(), wait));
      }
      mAnswerLayout.setError(mModel.error);
      updateEnabled(mModel.isBusy());
    } else {
      mPinEntry.setTexts(mModel.step == STEP_NEW_PIN
              ? R.string.security_enter_new_pin : R.string.security_confirm_new_pin,
          mModel.step == STEP_NEW_PIN ? getString(R.string.security_setup_choose_rules) : null);
      mPinEntry.error.setText(mModel.error);
      mPinEntry.refreshDots();
    }
  }

  private void updateEnabled(boolean busy) {
    mPrimary.setEnabled(!busy && !(mRecover && mModel.answerLocked && mModel.step == STEP_ANSWER));
    if (mRecover) {
      mAnswerLayout.setEnabled(!busy && !mModel.answerLocked);
      if (mPinEntry != null) mPinEntry.pad.setEnabled(!busy);
    } else if (mForm != null) {
      mForm.setEnabled(!busy);
    }
  }

  private void onPrimary() {
    if (mModel.isBusy()) return;
    if (mRecover) {
      checkAnswer();
    } else {
      saveQuestion();
    }
  }

  private void saveQuestion() {
    String question = mForm.readQuestion();
    char[] answer = mForm.readAnswer();
    if (question == null || answer == null) {
      if (answer != null) Arrays.fill(answer, '\0');
      return;
    }
    final PinManager pm = mPinManager;
    boolean started = mModel.run(OP_SAVE_QUESTION, () -> {
      try {
        pm.changeSecurityQuestion(question, answer);
        return Boolean.TRUE;
      } finally {
        Arrays.fill(answer, '\0');
      }
    });
    if (!started) Arrays.fill(answer, '\0');
  }

  private void checkAnswer() {
    if (mModel.isBusy() || mModel.answerLocked || mModel.step != STEP_ANSWER) return;
    Editable text = mAnswer.getText();
    if (text == null || text.length() == 0) return;
    final char[] answer = new char[text.length()];
    text.getChars(0, text.length(), answer, 0);
    final PinManager pm = mPinManager;
    boolean started = mModel.run(OP_CHECK_ANSWER, () -> {
      try {
        return pm.verifySecurityAnswer(answer);
      } finally {
        Arrays.fill(answer, '\0');
      }
    });
    if (!started) Arrays.fill(answer, '\0');
  }

  /** Check key on the new-PIN / confirm steps. */
  private void onPinSubmitted() {
    if (mModel.isBusy()) return;
    char[] typed = mModel.entry.take();
    try {
      if (mModel.step == STEP_NEW_PIN) {
        PinRules.Problem problem = PinRules.check(typed);
        if (problem != PinRules.Problem.OK) {
          setPinError(getString(SecurityText.pinProblem(problem)));
          return;
        }
        mModel.clearNewPin();
        mModel.newPin = typed.clone();
        mModel.error = null;
        mModel.step = STEP_CONFIRM_PIN;
        render();
      } else if (mModel.step == STEP_CONFIRM_PIN) {
        if (!CredentialHasher.constantTimeEquals(typed, mModel.newPin)) {
          mModel.clearNewPin();
          mModel.step = STEP_NEW_PIN;
          render();
          setPinError(getString(R.string.security_pin_mismatch));
          return;
        }
        final PinManager.ResetToken token = mModel.token;
        final char[] pin = mModel.newPin.clone();
        final PinManager pm = mPinManager;
        boolean started = token != null && mModel.run(OP_RESET, () -> {
          try {
            return pm.resetPin(token, pin);
          } finally {
            Arrays.fill(pin, '\0');
          }
        });
        if (!started) {
          Arrays.fill(pin, '\0');
          if (token == null) backToAnswer(getString(R.string.security_recover_expired));
        }
      }
    } finally {
      Arrays.fill(typed, '\0');
      mPinEntry.refreshDots();
    }
  }

  private void setPinError(CharSequence error) {
    mModel.error = error;
    mPinEntry.showError(error);
  }

  private void backToAnswer(@Nullable CharSequence error) {
    mModel.token = null;
    mModel.clearNewPin();
    mModel.entry.clear();
    mModel.step = STEP_ANSWER;
    mModel.error = error;
    render();
  }

  private void onOutcome(@Nullable SecureTaskViewModel.Outcome outcome) {
    if (outcome == null) return;
    mModel.consumeOutcome();
    switch (outcome.op) {
      case OP_SAVE_QUESTION:
        if (outcome.error != null) {
          SecurityText.toast(requireContext(), R.string.security_save_failed);
        } else {
          SecurityText.toast(requireContext(), R.string.security_question_saved);
          dismissAllowingStateLoss();
        }
        break;
      case OP_CHECK_ANSWER:
        onAnswerChecked(outcome.value instanceof PinManager.Result
            ? (PinManager.Result) outcome.value : null);
        break;
      case OP_RESET:
        if (Boolean.TRUE.equals(outcome.value)) {
          mModel.clearNewPin();
          mModel.token = null;
          SecurityText.toast(requireContext(), R.string.security_recover_done);
          getParentFragmentManager().setFragmentResult(LockScreenActivity.REQUEST_RECOVERED, new Bundle());
          dismissAllowingStateLoss();
        } else {
          backToAnswer(getString(R.string.security_recover_expired));
        }
        break;
      default:
        break;
    }
  }

  private void onAnswerChecked(@Nullable PinManager.Result result) {
    if (result == null) {
      mModel.error = getString(R.string.security_save_failed);
      render();
      return;
    }
    if (result.isOk() && result.resetToken != null) {
      mModel.token = result.resetToken;
      mModel.error = null;
      mAnswer.setText(null);
      mModel.step = STEP_NEW_PIN;
      render();
      return;
    }
    boolean locked = result.status == PinManager.Result.Status.LOCKED_OUT || result.waitMs > 0;
    if (locked) {
      mModel.answerLocked = true;
      mModel.error = getString(R.string.security_recover_locked,
          SecurityText.duration(getResources(), result.waitMs));
    } else {
      mModel.error = getString(R.string.security_recover_wrong);
    }
    render();
  }
}
