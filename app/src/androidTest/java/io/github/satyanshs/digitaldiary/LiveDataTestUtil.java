package io.github.satyanshs.digitaldiary;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.test.platform.app.InstrumentationRegistry;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/** Reads the first value a (Room) {@link LiveData} emits, observing it on the main thread. */
final class LiveDataTestUtil {
  private LiveDataTestUtil() {}

  static <T> T await(LiveData<T> liveData) throws InterruptedException, TimeoutException {
    AtomicReference<T> value = new AtomicReference<>();
    CountDownLatch latch = new CountDownLatch(1);
    Observer<T> observer = new Observer<T>() {
      @Override
      public void onChanged(T t) {
        value.set(t);
        latch.countDown();
        liveData.removeObserver(this);
      }
    };
    InstrumentationRegistry.getInstrumentation().runOnMainSync(
        () -> liveData.observeForever(observer));
    if (!latch.await(5, TimeUnit.SECONDS)) {
      InstrumentationRegistry.getInstrumentation().runOnMainSync(
          () -> liveData.removeObserver(observer));
      throw new TimeoutException("LiveData did not emit");
    }
    return value.get();
  }
}
