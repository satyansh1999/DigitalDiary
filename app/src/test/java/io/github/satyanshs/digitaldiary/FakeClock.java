package io.github.satyanshs.digitaldiary;

/** Manually advanced {@link Clock} for JVM tests. */
final class FakeClock implements Clock {
  /** Milliseconds since "boot". */
  long elapsed = 10_000_000L;
  /** Wall-clock time of "boot". */
  long bootWallTime = 1_700_000_000_000L;

  @Override
  public long elapsedRealtime() {
    return elapsed;
  }

  @Override
  public long currentTimeMillis() {
    return bootWallTime + elapsed;
  }

  void advance(long ms) {
    elapsed += ms;
  }

  /** Simulates a reboot {@code downtimeMs} after now, with {@code uptimeMs} since the new boot. */
  void reboot(long downtimeMs, long uptimeMs) {
    long wallNow = currentTimeMillis() + downtimeMs + uptimeMs;
    elapsed = uptimeMs;
    bootWallTime = wallNow - uptimeMs;
  }
}
