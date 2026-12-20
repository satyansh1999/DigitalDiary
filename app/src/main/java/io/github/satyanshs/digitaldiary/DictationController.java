package io.github.satyanshs.digitaldiary;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.RequiresPermission;

import java.util.ArrayList;
import java.util.Locale;

/**
 * On-device speech-to-text for {@link DayEditFragment}: wraps one {@link SpeechRecognizer} from
 * {@link SpeechRecognizer#createOnDeviceSpeechRecognizer} running a <b>segmented session</b>, so
 * dictation continues across pauses and each phrase arrives as a final segment.
 *
 * <p>Privacy: only the on-device recogniser is used (there is no fallback to the network
 * recogniser), audio is never stored, and recognised text is never logged; it is only handed to
 * the {@link Listener}.
 *
 * <p>Session length: the segmented session is of the
 * {@link RecognizerIntent#EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS} type with 5 minutes, so the
 * recogniser keeps listening across pauses. (The
 * {@link RecognizerIntent#EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS} type would end the
 * session after a silence, but Google's on-device service caps that silence at 10 seconds.)
 * Recognisers may ignore these values, so the controller also stops on its own after
 * {@link #IDLE_LIMIT_MS} without any recognised speech, and treats an early end of the session
 * like a stop.
 *
 * <p>API 33+ only (segmented sessions, {@link RecognitionListener#onSegmentResults},
 * {@link SpeechRecognizer#triggerModelDownload}): callers guard every use with
 * {@code Build.VERSION.SDK_INT >= 33}. All methods and callbacks run on the main thread.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
public final class DictationController {

  /** Why a session ended; see {@link Listener#onStopped}. */
  public enum StopReason {
    /** Stopped by the user, the idle limit or the recogniser ending the session normally. */
    DONE,
    /** Nothing was recognised. */
    NO_SPEECH,
    /** Microphone permission missing. */
    NO_PERMISSION,
    /** The recogniser does not support the language at all. */
    LANGUAGE_NOT_SUPPORTED,
    /** The language is supported but its offline model is not downloaded (yet). */
    LANGUAGE_NOT_DOWNLOADED,
    /** Another app is using the recogniser. */
    BUSY,
    /** The microphone could not be used. */
    AUDIO,
    /** Any other recogniser error. */
    OTHER
  }

  /** Receives the session's results on the main thread. */
  public interface Listener {
    /** The recogniser is listening (also called after {@link #start} succeeded). */
    void onListening();

    /** Live, not yet final text of the current phrase (replaces the previous partial text). */
    void onPartial(@NonNull String text);

    /** A final phrase, to be inserted into the field. */
    void onFinalSegment(@NonNull String text);

    /**
     * The session has ended. Called once per started session.
     *
     * @param errorCode the {@link SpeechRecognizer} error code, or 0 when there was none
     */
    void onStopped(@NonNull StopReason reason, int errorCode);
  }

  /**
   * Session length asked of the recogniser, and the app's own stop after this long without any
   * recognised speech (the "session limit").
   */
  static final long IDLE_LIMIT_MS = 5 * 60 * 1000;
  /** How long {@link #stop} waits for the last segment before giving up. */
  private static final long STOP_TIMEOUT_MS = 3000;

  private final Context mContext;
  private final Listener mListener;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private final Runnable mIdleStop = this::stop;
  /** Ends the session if the recogniser does not report its end soon after {@link #stop}. */
  private final Runnable mStopTimeout = this::cancel;
  @Nullable
  private SpeechRecognizer mRecognizer;
  private boolean mListening;
  /** True once a final segment arrived in the current session. */
  private boolean mGotSegment;

  /**
   * @return true if dictation can be offered (R7): API 33+ and an on-device recogniser exists.
   *         Callers check {@code SDK_INT >= 33} first (lint requires it for this class); the
   *         check is repeated here so the method is correct on its own.
   */
  @SuppressLint("ObsoleteSdkInt")
  public static boolean isAvailable(@NonNull Context context) {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
  }

  public DictationController(@NonNull Context context, @NonNull Listener listener) {
    mContext = context.getApplicationContext();
    mListener = listener;
  }

  /** @return true between {@link #start} and {@link Listener#onStopped}. */
  public boolean isListening() {
    return mListening;
  }

  /**
   * Starts a segmented on-device session in the device's current language. The caller must hold
   * {@code RECORD_AUDIO}. Does nothing if already listening.
   */
  @MainThread
  @RequiresPermission(android.Manifest.permission.RECORD_AUDIO)
  public void start() {
    if (mListening) return;
    mListening = true;
    mGotSegment = false;
    resetIdleTimer();
    recognizer().startListening(buildIntent());
    mListener.onListening();
  }

  /**
   * Stops listening gracefully: the recogniser finishes the current phrase (delivered as a final
   * segment) and then ends the session.
   */
  @MainThread
  public void stop() {
    mHandler.removeCallbacks(mIdleStop);
    if (mListening && mRecognizer != null) {
      mRecognizer.stopListening();
      mHandler.removeCallbacks(mStopTimeout);
      mHandler.postDelayed(mStopTimeout, STOP_TIMEOUT_MS);
    }
  }

  /**
   * Ends the session at once, dropping the phrase in progress (navigation away, rotation, app in
   * the background). Calls {@link Listener#onStopped} with {@link StopReason#DONE} if listening.
   */
  @MainThread
  public void cancel() {
    mHandler.removeCallbacks(mIdleStop);
    mHandler.removeCallbacks(mStopTimeout);
    if (mRecognizer != null) mRecognizer.cancel();
    finish(StopReason.DONE, 0);
  }

  /** Cancels any session and releases the recogniser. The controller can still be started again. */
  @MainThread
  public void release() {
    mHandler.removeCallbacks(mIdleStop);
    mHandler.removeCallbacks(mStopTimeout);
    mListening = false; // no onStopped: the caller is going away
    if (mRecognizer != null) {
      mRecognizer.destroy();
      mRecognizer = null;
    }
  }

  /**
   * Asks the on-device recogniser to download the model for the current language (it may show
   * its own UI or notification). Used after {@link StopReason#LANGUAGE_NOT_DOWNLOADED}.
   */
  @MainThread
  public void triggerModelDownload() {
    recognizer().triggerModelDownload(buildIntent());
  }

  @NonNull
  private SpeechRecognizer recognizer() {
    if (mRecognizer == null) {
      mRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(mContext);
      mRecognizer.setRecognitionListener(new Callbacks());
    }
    return mRecognizer;
  }

  @NonNull
  private static Intent buildIntent() {
    Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
    intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
    intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
    // Segmented session: the extra's value names the extra that defines the session's length,
    // which must be set too.
    intent.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,
        RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS);
    // Must be an int: Google's on-device service reads these lengths with getInt(); a long reads
    // as 0 and the segmented session is then ignored (seen in logcat on an API 35 emulator).
    intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, (int) IDLE_LIMIT_MS);
    return intent;
  }

  private void resetIdleTimer() {
    mHandler.removeCallbacks(mIdleStop);
    mHandler.postDelayed(mIdleStop, IDLE_LIMIT_MS);
  }

  /** Ends the session once and tells the listener. */
  private void finish(@NonNull StopReason reason, int errorCode) {
    mHandler.removeCallbacks(mIdleStop);
    mHandler.removeCallbacks(mStopTimeout);
    if (!mListening) return;
    mListening = false;
    mListener.onStopped(reason, errorCode);
  }

  @Nullable
  private static String firstResult(@Nullable Bundle results) {
    if (results == null) return null;
    ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
    return list == null || list.isEmpty() ? null : list.get(0);
  }

  /** Maps a {@link SpeechRecognizer} error code to a {@link StopReason}. */
  @NonNull
  static StopReason reasonFor(int error, boolean gotSegment) {
    switch (error) {
      case SpeechRecognizer.ERROR_NO_MATCH:
      case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
        // A session that already produced text simply ended.
        return gotSegment ? StopReason.DONE : StopReason.NO_SPEECH;
      case SpeechRecognizer.ERROR_CLIENT:
        // Reported after stopListening()/cancel() by some recognisers.
        return StopReason.DONE;
      case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
        return StopReason.NO_PERMISSION;
      case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
        return StopReason.LANGUAGE_NOT_SUPPORTED;
      case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
        return StopReason.LANGUAGE_NOT_DOWNLOADED;
      case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
      case SpeechRecognizer.ERROR_TOO_MANY_REQUESTS:
        return StopReason.BUSY;
      case SpeechRecognizer.ERROR_AUDIO:
        return StopReason.AUDIO;
      default:
        return StopReason.OTHER;
    }
  }

  /** Never logs results: they are the user's diary text. */
  private final class Callbacks implements RecognitionListener {
    @Override public void onReadyForSpeech(Bundle params) {}
    @Override public void onBeginningOfSpeech() { if (mListening) resetIdleTimer(); }
    @Override public void onRmsChanged(float rmsdB) {}
    @Override public void onBufferReceived(byte[] buffer) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onEvent(int eventType, Bundle params) {}

    @Override
    public void onPartialResults(Bundle partialResults) {
      if (!mListening) return;
      String text = firstResult(partialResults);
      if (text != null) {
        resetIdleTimer();
        mListener.onPartial(text);
      }
    }

    @Override
    public void onSegmentResults(@NonNull Bundle segmentResults) {
      deliver(firstResult(segmentResults));
    }

    @Override
    public void onEndOfSegmentedSession() {
      finish(StopReason.DONE, 0);
    }

    /** A recogniser without segmented sessions ends with one ordinary result. */
    @Override
    public void onResults(Bundle results) {
      deliver(firstResult(results));
      finish(StopReason.DONE, 0);
    }

    @Override
    public void onError(int error) {
      finish(reasonFor(error, mGotSegment), error);
    }

    private void deliver(@Nullable String text) {
      if (!mListening || text == null || text.trim().isEmpty()) return;
      mGotSegment = true;
      resetIdleTimer();
      mListener.onFinalSegment(text);
    }
  }
}
