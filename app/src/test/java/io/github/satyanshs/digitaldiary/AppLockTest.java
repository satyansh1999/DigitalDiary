package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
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
  public void skipNextLock_longAbsenceIsLockedBeforeForegroundEvent() {
    // ProcessLifecycleOwner reports ON_START only after MainActivity.onStart() has asked
    // isLocked(), so isLocked() itself must already apply the time limit.
    long ms = 1_000_000L;
    AppLock.markUnlocked();
    AppLock.skipNextLock();

    AppLock.onAppBackgrounded(1_000 * ms);
    assertTrue(AppLock.isLocked((1_000 + AppLock.SKIP_LOCK_MAX_AWAY_MS + 1) * ms));
  }

  @Test
  public void skipNextLock_shortAbsenceStaysUnlocked() {
    long ms = 1_000_000L;
    AppLock.markUnlocked();
    AppLock.skipNextLock();

    AppLock.onAppBackgrounded(1_000 * ms);
    assertFalse(AppLock.isLocked((1_000 + 5_000) * ms));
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
  @Test
  public void launchExternal_runsWithSkipPending() {
    AppLock.markUnlocked();
    final boolean[] ran = {false};
    assertTrue(AppLock.launchExternal(() -> {
      ran[0] = true;
      assertTrue(AppLock.isSkipNextLockPending());
    }));
    assertTrue(ran[0]);

    // The picker is open: going to the background does not lock.
    AppLock.onAppBackgrounded();
    assertFalse(AppLock.isLocked());
  }

  @Test
  public void launchExternal_failureWithdrawsTheSkip() {
    AppLock.markUnlocked();
    assertFalse(AppLock.launchExternal(() -> {
      throw new IllegalStateException("no activity found");
    }));
    assertFalse(AppLock.isSkipNextLockPending());
    AppLock.onAppBackgrounded();
    assertTrue(AppLock.isLocked());
  }

  @Test
  public void pickerReturningQuickly_cancelInCallbackRestoresLocking() {
    // The picker returned before ProcessLifecycleOwner reported a stop: no background/foreground
    // events happened, so the result callback must cancel the skip itself.
    AppLock.markUnlocked();
    AppLock.launchExternal(() -> { });
    AppLock.cancelSkipNextLock(); // first thing in the result callback
    AppLock.onAppBackgrounded();
    assertTrue(AppLock.isLocked());
  }

  @Test
  public void lockNow_locksAndWithdrawsPendingSkip() {
    AppLock.markUnlocked();
    AppLock.skipNextLock();
    AppLock.lockNow();
    assertTrue(AppLock.isLocked());
    assertFalse(AppLock.isSkipNextLockPending());
  }

  @Test
  public void lockNow_thenUnlock_isUnlocked() {
    AppLock.lockNow();
    AppLock.markUnlocked();
    assertFalse(AppLock.isLocked());
  }

  @Test
  public void writeRequest_waitsForTheUnlockAndIsTakenOnce() {
    AppLock.requestWrite(20261120);
    assertEquals("hidden while locked", 0, AppLock.writeRequest());

    AppLock.markUnlocked();
    assertEquals(20261120, AppLock.writeRequest());
    AppLock.clearWriteRequest();
    assertEquals(0, AppLock.writeRequest());
  }

  @Test
  public void writeRequest_expiresWhenTheUnlockIsAbandoned() {
    AppLock.requestWrite(20261120);
    AppLock.onAppBackgrounded();
    AppLock.markUnlocked();
    assertEquals(0, AppLock.writeRequest());
  }

  @Test
  public void writeRequest_expiresDuringATripToAnotherApp() {
    AppLock.markUnlocked();
    AppLock.requestWrite(20261120);
    AppLock.skipNextLock();
    AppLock.onAppBackgrounded();
    AppLock.onAppForegrounded();
    assertFalse(AppLock.isLocked());
    assertEquals(0, AppLock.writeRequest());
  }

  @Test
  public void lockNow_withdrawsWriteRequest() {
    AppLock.markUnlocked();
    AppLock.requestWrite(20261120);
    AppLock.lockNow();
    AppLock.markUnlocked();
    assertEquals(0, AppLock.writeRequest());
  }
}
