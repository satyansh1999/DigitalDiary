package io.github.satyanshs.digitaldiary;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/**
 * View holder for {@code view_pin_pad_entry.xml}: a title, a message, an inline error and a
 * {@link PinPadView} in {@link PinPadView#MODE_VISIBLE}, wired to a {@link PinBuffer}.
 *
 * <p>Typing updates the dots; at {@link PinRules#MAX_LENGTH} digits further digits are ignored.
 * {@code onSubmit} runs when the check key is pressed with at least one digit typed.
 */
final class PinEntryViews {

  final TextView title;
  final TextView message;
  final TextView error;
  final PinPadView pad;
  private final PinBuffer mBuffer;

  PinEntryViews(@NonNull View root, @NonNull PinBuffer buffer, @NonNull Runnable onSubmit) {
    title = root.findViewById(R.id.pin_entry_title);
    message = root.findViewById(R.id.pin_entry_message);
    error = root.findViewById(R.id.pin_entry_error);
    pad = root.findViewById(R.id.pin_entry_pad);
    mBuffer = buffer;
    pad.setMode(PinPadView.MODE_VISIBLE);
    pad.setListener(new PinPadView.Listener() {
      @Override
      public void onDigit(char digit) {
        if (mBuffer.length() < PinRules.MAX_LENGTH) {
          mBuffer.append(digit);
          error.setText(null);
        }
        refreshDots();
      }

      @Override
      public void onBackspace() {
        mBuffer.backspace();
        refreshDots();
      }

      @Override
      public void onCheck() {
        if (!mBuffer.isEmpty()) onSubmit.run();
      }
    });
    refreshDots();
  }

  void setTexts(@StringRes int titleRes, @Nullable CharSequence messageText) {
    title.setText(titleRes);
    message.setText(messageText);
    // INVISIBLE (not GONE) plus minLines=2 in the layout keeps the pad in the same place on
    // every step, so it does not jump under the user's finger.
    message.setVisibility(messageText == null ? View.INVISIBLE : View.VISIBLE);
  }

  void showError(@Nullable CharSequence text) {
    error.setText(text);
    if (text != null) pad.shake();
  }

  void refreshDots() {
    pad.setFilledCount(mBuffer.length());
  }
}
