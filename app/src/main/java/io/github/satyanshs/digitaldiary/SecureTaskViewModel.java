package io.github.satyanshs.digitaldiary;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

/**
 * Base ViewModel for security screens: runs one slow task at a time on {@link SecurityExecutor}
 * and publishes its {@link Outcome} as LiveData, so a result that arrives during a rotation is
 * delivered to the recreated screen instead of being lost.
 *
 * <p>Subclasses keep the screen's in-progress secrets (typed PIN digits etc.) in fields and wipe
 * them in {@link #onCleared()}. Nothing here is saved to a Bundle, so after process death the
 * screen starts again from its first step.
 */
public class SecureTaskViewModel extends ViewModel {

  /** Result of one task. Exactly one of {@link #value} / {@link #error} is meaningful. */
  public static final class Outcome {
    /** Caller-chosen code identifying which operation produced this outcome. */
    public final int op;
    @Nullable public final Object value;
    @Nullable public final Exception error;

    Outcome(int op, @Nullable Object value, @Nullable Exception error) {
      this.op = op;
      this.value = value;
      this.error = error;
    }
  }

  private final MutableLiveData<Outcome> mOutcome = new MutableLiveData<>();
  private final MutableLiveData<Boolean> mBusyLive = new MutableLiveData<>(false);
  private boolean mBusy;

  /** @return the latest unconsumed outcome (null after {@link #consumeOutcome()}). */
  @NonNull
  public LiveData<Outcome> getOutcome() {
    return mOutcome;
  }

  /** @return true while a task is running; observe to show progress and disable input. */
  @NonNull
  public LiveData<Boolean> getBusy() {
    return mBusyLive;
  }

  public boolean isBusy() {
    return mBusy;
  }

  /** Marks the current outcome as handled so it is not delivered again after a rotation. */
  @MainThread
  public void consumeOutcome() {
    mOutcome.setValue(null);
  }

  /**
   * Starts {@code task} unless another is running.
   *
   * @return false (and does nothing) if busy
   */
  @MainThread
  protected <T> boolean run(int op, @NonNull SecurityExecutor.Task<T> task) {
    if (mBusy) return false;
    mBusy = true;
    mBusyLive.setValue(true);
    SecurityExecutor.execute(task, new SecurityExecutor.Callback<T>() {
      @Override
      public void onSuccess(T result) {
        finish(new Outcome(op, result, null));
      }

      @Override
      public void onError(@NonNull Exception e) {
        finish(new Outcome(op, null, e));
      }
    });
    return true;
  }

  private void finish(Outcome outcome) {
    mBusy = false;
    mBusyLive.setValue(false);
    mOutcome.setValue(outcome);
  }
}
