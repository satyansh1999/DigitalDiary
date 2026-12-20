package io.github.satyanshs.digitaldiary;

/**
 * Time source injected into {@link PinManager}, so lockout logic can be tested on the JVM with a
 * fake clock. On Android it is {@code SystemClock.elapsedRealtime()} and
 * {@code System.currentTimeMillis()} (see {@link SecurityEnv}).
 *
 * <p>Lockout waits are measured with {@link #elapsedRealtime()}, so changing the device date or
 * time cannot shorten them. Elapsed-realtime restarts from about zero after a reboot;
 * {@link PinManager} detects a reboot (see there) and then restarts the wait from the beginning.
 */
public interface Clock {
  /** @return milliseconds since boot, including deep sleep. */
  long elapsedRealtime();

  /** @return wall-clock time in milliseconds; only used to notice that the device rebooted. */
  long currentTimeMillis();
}
