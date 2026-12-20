package io.github.satyanshs.digitaldiary;

import android.text.Editable;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Arrays;

/**
 * View holder for {@code sheet_security_question_form.xml}: a dropdown of preset questions
 * ({@code R.array.security_preset_questions}) plus "Write my own question…", an optional custom
 * question field, and the answer field.
 */
final class QuestionForm {

  private final TextInputLayout mMenuLayout;
  private final MaterialAutoCompleteTextView mMenu;
  private final TextInputLayout mCustomLayout;
  private final EditText mCustom;
  private final TextInputLayout mAnswerLayout;
  private final EditText mAnswer;
  private final String[] mPresets;
  private final String mCustomOption;

  QuestionForm(@NonNull View root) {
    mMenuLayout = root.findViewById(R.id.question_menu_layout);
    mMenu = root.findViewById(R.id.question_menu);
    mCustomLayout = root.findViewById(R.id.question_custom_layout);
    mCustom = root.findViewById(R.id.question_custom);
    mAnswerLayout = root.findViewById(R.id.question_answer_layout);
    mAnswer = root.findViewById(R.id.question_answer);

    mPresets = root.getResources().getStringArray(R.array.security_preset_questions);
    mCustomOption = root.getResources().getString(R.string.security_question_custom_option);
    String[] items = Arrays.copyOf(mPresets, mPresets.length + 1);
    items[mPresets.length] = mCustomOption;
    mMenu.setSimpleItems(items);
    mMenu.setOnItemClickListener((parent, view, position, id) -> {
      mMenuLayout.setError(null);
      updateCustomVisibility();
      if (isCustomSelected()) mCustom.requestFocus();
    });
    updateCustomVisibility(); // after a rotation the dropdown text is restored
  }

  private boolean isCustomSelected() {
    return mCustomOption.contentEquals(mMenu.getText());
  }

  private void updateCustomVisibility() {
    mCustomLayout.setVisibility(isCustomSelected() ? View.VISIBLE : View.GONE);
  }

  /** Selects {@code question}: a preset if it is one, otherwise the custom field. */
  void prefill(@Nullable String question) {
    if (question == null) return;
    if (Arrays.asList(mPresets).contains(question)) {
      mMenu.setText(question, false);
    } else {
      mMenu.setText(mCustomOption, false);
      mCustom.setText(question);
    }
    updateCustomVisibility();
  }

  /** @return the chosen question, or null after showing an error. */
  @Nullable
  String readQuestion() {
    String selected = mMenu.getText().toString();
    if (selected.isEmpty()) {
      mMenuLayout.setError(mMenuLayout.getResources().getString(R.string.security_question_error_choose));
      return null;
    }
    mMenuLayout.setError(null);
    if (!isCustomSelected()) return selected;
    String custom = mCustom.getText().toString().trim();
    if (custom.isEmpty()) {
      mCustomLayout.setError(mCustomLayout.getResources().getString(R.string.security_question_error_custom));
      return null;
    }
    mCustomLayout.setError(null);
    return custom;
  }

  /** @return the answer characters (the caller wipes them), or null after showing an error. */
  @Nullable
  char[] readAnswer() {
    Editable text = mAnswer.getText();
    if (text == null || !PinManager.isAcceptableAnswer(text)) {
      mAnswerLayout.setError(mAnswerLayout.getResources().getString(R.string.security_question_error_answer));
      return null;
    }
    mAnswerLayout.setError(null);
    char[] answer = new char[text.length()];
    text.getChars(0, text.length(), answer, 0);
    return answer;
  }

  void clearAnswer() {
    mAnswer.setText(null);
  }

  void setEnabled(boolean enabled) {
    mMenuLayout.setEnabled(enabled);
    mCustomLayout.setEnabled(enabled);
    mAnswerLayout.setEnabled(enabled);
  }
}
