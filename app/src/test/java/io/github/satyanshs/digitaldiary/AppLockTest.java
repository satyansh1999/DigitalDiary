package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Local (JVM) tests for {@link AppLock}'s lock state. They call the package-private
 * foreground/background hooks directly instead of going through ProcessLifecycleOwner.
 */
public class AppLockTest {

  @Before
  public void setUp() {
    AppLock.reset();
  }

  @After
  public void tearDown() {
    AppLock.reset();
  }

  @Test
  public void startsLocked() {
    assertTrue(AppLock.isLocked());
  }

  @Test
  public void unlockThenBackground_locksAgain() {
    AppLock.markUnlocked();
    assertFalse(AppLock.isLocked());

    AppLock.onAppBackgrounded();
    assertTrue(AppLock.isLocked());
  }

  @Test
  public void skipNextLock_keepsUnlockedForOneBackgroundTrip() {
    AppLock.markUnlocked();
    AppLock.skipNextLock();

    AppLock.onAppBackgrounded();
    assertFalse(AppLock.isLocked());

    // Coming back uses up the skip, so the next trip to the background locks again.
    AppLock.onAppForegrounded();
    AppLock.onAppBackgrounded();
    assertTrue(AppLock.isLocked());
  }

  @Test
  public void skipNextLock_locksAnywayAfterLongAbsence() {
    long ms = 1_000_000L;
    AppLock.markUnlocked();
    AppLock.skipNextLock();

    AppLock.onAppBackgrounded(1_000 * ms);
    AppLock.onAppForegrounded((1_000 + AppLock.SKIP_LOCK_MAX_AWAY_MS + 1) * ms);
    assertTrue(AppLock.isLocked());
  }

  @Test
  public void skipNextLock_shortAbsenceStaysUnlocked() {
    long ms = 1_000_000L;
    AppLock.markUnlocked();
    AppLock.skipNextLock();

    AppLock.onAppBackgrounded(1_000 * ms);
    AppLock.onAppForegrounded((1_000 + 5_000) * ms);
    assertFalse(AppLock.isLocked());
  }

  @Test
  public void cancelSkipNextLock_restoresNormalLocking() {
    AppLock.markUnlocked();
    AppLock.skipNextLock();
    AppLock.cancelSkipNextLock();

    AppLock.onAppBackgrounded();
    assertTrue(AppLock.isLocked());
  }
}
