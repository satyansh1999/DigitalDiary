package io.github.satyanshs.digitaldiary;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * A yes/no confirmation that survives rotation (unlike {@link Dialogs}, whose plain AlertDialogs
 * are closed on rotation). Material alert style; the destructive variant has a red positive
 * button; the window is marked secure ({@link SecureDialogFragment}).
 *
 * <p>The answer comes back through the Fragment Result API, on the FragmentManager the dialog
 * was shown with, under the caller's request key: {@link #isConfirmed(Bundle)} is true for the
 * positive button, false for the negative button, Back or a tap outside. The optional
 * {@link Builder#payload(Bundle)} (e.g. the id of the row to delete) is handed back with
 * {@link #payload(Bundle)}, so nothing needs to be kept in fields across rotation.
 *
 * <pre>{@code
 * // In a Fragment, e.g. onCreate (or onViewCreated with getViewLifecycleOwner()):
 * getChildFragmentManager().setFragmentResultListener(REQUEST_DELETE, this, (key, result) -> {
 *   if (ConfirmDialogFragment.isConfirmed(result)) {
 *     UUID id = (UUID) ConfirmDialogFragment.payload(result).getSerializable("id");
 *     ...
 *   }
 * });
 * // When the user asks to delete:
 * Bundle payload = new Bundle();
 * payload.putSerializable("id", entry.getId());
 * ConfirmDialogFragment.builder(REQUEST_DELETE)
 *     .title(R.string.delete_entry_title)
 *     .message(R.string.delete_entry_message)
 *     .positiveButton(R.string.action_delete)
 *     .destructive(true)
 *     .payload(payload)
 *     .show(getChildFragmentManager(), "confirm_delete");
 * }</pre>
 * Use the same FragmentManager for {@code show} and for the listener (a Fragment's
 * {@code getChildFragmentManager()}, or an Activity's {@code getSupportFragmentManager()}).
 */
public class ConfirmDialogFragment extends SecureDialogFragment {

  /** Result key: boolean, true if the positive button was pressed. */
  public static final String RESULT_CONFIRMED = "confirm_dialog_confirmed";
  /** Result key: the Bundle passed to {@link Builder#payload(Bundle)} (empty if none). */
  public static final String RESULT_PAYLOAD = "confirm_dialog_payload";

  private static final String ARG_REQUEST_KEY = "request_key";
  private static final String ARG_TITLE_RES = "title_res";
  private static final String ARG_TITLE = "title";
  private static final String ARG_MESSAGE_RES = "message_res";
  private static final String ARG_MESSAGE = "message";
  private static final String ARG_POSITIVE_RES = "positive_res";
  private static final String ARG_NEGATIVE_RES = "negative_res";
  private static final String RESULT_NEUTRAL = "confirm_dialog_neutral";
  private static final String ARG_NEUTRAL_RES = "neutral_res";
  private static final String ARG_DESTRUCTIVE = "destructive";
  private static final String ARG_PAYLOAD = "payload";
  private static final String STATE_DELIVERED = "delivered";

  private boolean mDelivered;

  /** @return a builder whose result is delivered under {@code requestKey}. */
  @NonNull
  public static Builder builder(@NonNull String requestKey) {
    return new Builder(requestKey);
  }

  /** @return true if {@code result} (from the result listener) means "confirmed". */
  public static boolean isConfirmed(@NonNull Bundle result) {
    return result.getBoolean(RESULT_CONFIRMED, false);
  }

  /** @return whether the third button was pressed ({@link Builder#neutralButton}). */
  public static boolean isNeutral(@NonNull Bundle result) {
    return result.getBoolean(RESULT_NEUTRAL, false);
  }

  /** @return the payload given to the builder, or an empty Bundle. */
  @NonNull
  public static Bundle payload(@NonNull Bundle result) {
    Bundle payload = result.getBundle(RESULT_PAYLOAD);
    return payload == null ? new Bundle() : payload;
  }

  /** Collects the dialog's texts and options; all are kept in the fragment arguments. */
  public static final class Builder {
    private final Bundle mArgs = new Bundle();

    private Builder(@NonNull String requestKey) {
      mArgs.putString(ARG_REQUEST_KEY, requestKey);
    }

    @NonNull
    public Builder title(@StringRes int title) {
      mArgs.putInt(ARG_TITLE_RES, title);
      return this;
    }

    /** Title text already formatted (e.g. with the month name). */
    @NonNull
    public Builder title(@NonNull CharSequence title) {
      mArgs.putCharSequence(ARG_TITLE, title);
      return this;
    }

    @NonNull
    public Builder message(@StringRes int message) {
      mArgs.putInt(ARG_MESSAGE_RES, message);
      return this;
    }

    /** Message text already formatted (e.g. a plural with a count). */
    @NonNull
    public Builder message(@NonNull CharSequence message) {
      mArgs.putCharSequence(ARG_MESSAGE, message);
      return this;
    }

    /** Positive button label; default "OK". */
    @NonNull
    public Builder positiveButton(@StringRes int label) {
      mArgs.putInt(ARG_POSITIVE_RES, label);
      return this;
    }

    /** Negative button label; default "Cancel". */
    @NonNull
    public Builder negativeButton(@StringRes int label) {
      mArgs.putInt(ARG_NEGATIVE_RES, label);
      return this;
    }

    /** A third button, for example Discard next to Save; see {@link #isNeutral}. None by default. */
    @NonNull
    public Builder neutralButton(@StringRes int label) {
      mArgs.putInt(ARG_NEUTRAL_RES, label);
      return this;
    }

    /** Red positive button, for irreversible actions. Default false. */
    @NonNull
    public Builder destructive(boolean destructive) {
      mArgs.putBoolean(ARG_DESTRUCTIVE, destructive);
      return this;
    }

    /** Data handed back unchanged with the result (must be parcelable/serializable content). */
    @NonNull
    public Builder payload(@NonNull Bundle payload) {
      mArgs.putBundle(ARG_PAYLOAD, payload);
      return this;
    }

    @NonNull
    public ConfirmDialogFragment build() {
      ConfirmDialogFragment dialog = new ConfirmDialogFragment();
      dialog.setArguments(new Bundle(mArgs));
      return dialog;
    }

    /**
     * Shows the dialog with tag {@code tag}, unless one with that tag is already showing (double
     * taps) or {@code fm} has saved its state (it would throw).
     *
     * @return true if it was shown
     */
    public boolean show(@NonNull FragmentManager fm, @NonNull String tag) {
      if (fm.isStateSaved() || fm.findFragmentByTag(tag) != null) return false;
      build().show(fm, tag);
      return true;
    }
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    if (savedInstanceState != null) {
      mDelivered = savedInstanceState.getBoolean(STATE_DELIVERED, false);
    }
  }

  @NonNull
  @Override
  public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
    Bundle args = requireArguments();
    MaterialAlertDialogBuilder builder = args.getBoolean(ARG_DESTRUCTIVE, false)
        ? Dialogs.destructive(requireContext())
        : Dialogs.builder(requireContext());
    CharSequence title = text(args, ARG_TITLE, ARG_TITLE_RES);
    if (title != null) builder.setTitle(title);
    CharSequence message = text(args, ARG_MESSAGE, ARG_MESSAGE_RES);
    if (message != null) builder.setMessage(message);
    builder.setPositiveButton(args.getInt(ARG_POSITIVE_RES, android.R.string.ok),
        (d, which) -> deliver(true, false));
    builder.setNegativeButton(args.getInt(ARG_NEGATIVE_RES, R.string.action_cancel),
        (d, which) -> deliver(false, false));
    int neutral = args.getInt(ARG_NEUTRAL_RES, 0);
    if (neutral != 0) {
      builder.setNeutralButton(neutral, (d, which) -> deliver(false, true));
    }
    return builder.create();
  }

  @Nullable
  private CharSequence text(@NonNull Bundle args, @NonNull String textKey, @NonNull String resKey) {
    CharSequence text = args.getCharSequence(textKey);
    if (text != null) return text;
    int res = args.getInt(resKey, 0);
    return res == 0 ? null : getText(res);
  }

  @Override
  public void onCancel(@NonNull DialogInterface dialog) {
    super.onCancel(dialog);
    deliver(false, false);
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putBoolean(STATE_DELIVERED, mDelivered);
  }

  /** Sends the answer once. */
  private void deliver(boolean confirmed, boolean neutral) {
    if (mDelivered) return;
    mDelivered = true;
    Bundle args = requireArguments();
    Bundle result = new Bundle();
    result.putBoolean(RESULT_CONFIRMED, confirmed);
    result.putBoolean(RESULT_NEUTRAL, neutral);
    Bundle payload = args.getBundle(ARG_PAYLOAD);
    result.putBundle(RESULT_PAYLOAD, payload == null ? new Bundle() : payload);
    String key = args.getString(ARG_REQUEST_KEY);
    if (key != null) getParentFragmentManager().setFragmentResult(key, result);
  }
}
