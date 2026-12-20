package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Before;
import org.junit.Test;

import java.security.SecureRandom;

/**
 * JVM tests for {@link PinManager} with an in-memory store and a fake clock: setup, checks,
 * persistent lockouts (including across a new PinManager and a reboot), reset tokens and
 * malformed records.
 */
public class PinManagerTest {

  private static final long SECOND = 1000;
  private static final long MINUTE = 60 * SECOND;
  private static final long HOUR = 60 * MINUTE;

  private InMemoryKeyValueStore mStore;
  private FakeClock mClock;
  private PinManager mPm;

  private PinManager newManager() {
    return new PinManager(mStore, mClock, new CredentialHasher(new SecureRandom(), 1_000));
  }

  @Before
  public void setUp() {
    mStore = new InMemoryKeyValueStore();
    mClock = new FakeClock();
    mPm = newManager();
  }

  private void setUpCredentials() {
    mPm.setInitialCredentials("52463".toCharArray(), "  First pet?  ", "Mr. Fluffy".toCharArray());
  }

  private PinManager.Result verify(String pin) {
    return mPm.verifyPin(pin.toCharArray());
  }

  private PinManager.Result answer(String answer) {
    return mPm.verifySecurityAnswer(answer.toCharArray());
  }

  @Test
  public void freshStore_hasNoPin() {
    assertFalse(mPm.isPinSet());
    assertNull(mPm.getSecurityQuestion());
    assertEquals(0, mPm.getPinLockoutMs());
  }

  @Test
  public void setup_storesHashesNotSecrets() {
    setUpCredentials();
    assertTrue(mPm.isPinSet());
    assertEquals("First pet?", mPm.getSecurityQuestion());
    String pinRecord = mStore.getString(PinManager.KEY_PIN);
    String answerRecord = mStore.getString(PinManager.KEY_ANSWER);
    assertNotNull(pinRecord);
    assertNotNull(answerRecord);
    assertFalse(pinRecord.contains("52463"));
    assertFalse(answerRecord.toLowerCase().contains("fluffy"));
  }

  @Test
  public void pinFailures_countWrongAttemptsAndResetOnSuccess() {
    setUpCredentials();
    assertEquals(0, mPm.getPinFailures());
    verify("13524");
    verify("13524");
    assertEquals(2, mPm.getPinFailures());
    // Persisted: a new manager on the same store (an app restart) sees the same count.
    assertEquals(2, newManager().getPinFailures());
    assertTrue(verify("52463").isOk());
    assertEquals(0, mPm.getPinFailures());
  }

  @Test
  public void setup_twice_isRefused() {
    setUpCredentials();
    try {
      mPm.setInitialCredentials("13524".toCharArray(), "Q", "answer".toCharArray());
      fail();
    } catch (IllegalStateException expected) {
      // ok
    }
    assertTrue(verify("52463").isOk());
  }

  @Test
  public void setup_validatesInput() {
    expectIae(() -> mPm.setInitialCredentials("12345".toCharArray(), "Q", "answer".toCharArray()));
    expectIae(() -> mPm.setInitialCredentials("52463".toCharArray(), "   ", "answer".toCharArray()));
    expectIae(() -> mPm.setInitialCredentials("52463".toCharArray(), "Q", "a!".toCharArray()));
    assertFalse(mPm.isPinSet());
  }

  @Test
  public void setup_failedCommit_throws() {
    mStore.failCommits = true;
    try {
      setUpCredentials();
      fail();
    } catch (IllegalStateException expected) {
      // ok
    }
  }

  @Test
  public void verifyPin_correctAndWrong() {
    setUpCredentials();
    assertEquals(PinManager.Result.Status.WRONG, verify("52464").status);
    assertEquals(0, verify("11111").waitMs);
    assertTrue(verify("52463").isOk());
  }

  @Test
  public void pinLockout_schedule() {
    setUpCredentials();
    long[] expectedWait = {0, 0, 0, 0, 30 * SECOND, MINUTE, 5 * MINUTE, 15 * MINUTE, 30 * MINUTE,
        60 * MINUTE, 60 * MINUTE};
    for (int attempt = 1; attempt <= expectedWait.length; attempt++) {
      PinManager.Result r = verify("11112");
      assertEquals("attempt " + attempt, PinManager.Result.Status.WRONG, r.status);
      assertEquals("attempt " + attempt, expectedWait[attempt - 1], r.waitMs);
      mClock.advance(r.waitMs); // wait it out
    }
  }

  @Test
  public void lockedOut_rejectsWithoutCheckingEvenTheRightPin() {
    setUpCredentials();
    for (int i = 0; i < 5; i++) verify("11112");
    mClock.advance(10 * SECOND);
    PinManager.Result r = verify("52463");
    assertEquals(PinManager.Result.Status.LOCKED_OUT, r.status);
    assertEquals(20 * SECOND, r.waitMs);
    assertEquals(20 * SECOND, mPm.getPinLockoutMs());
    // A locked-out attempt is not counted.
    assertEquals(5, mStore.getLong("pin.fails", -1));
    mClock.advance(20 * SECOND);
    assertTrue(verify("52463").isOk());
    assertEquals(-1, mStore.getLong("pin.fails", -1));
  }

  @Test
  public void success_resetsCounter() {
    setUpCredentials();
    for (int i = 0; i < 4; i++) verify("11112");
    assertTrue(verify("52463").isOk());
    for (int i = 0; i < 4; i++) assertEquals(0, verify("11112").waitMs);
  }

  @Test
  public void lockout_persistsAcrossNewManager() {
    setUpCredentials();
    for (int i = 0; i < 7; i++) {
      mClock.advance(mPm.getPinLockoutMs());
      verify("11112");
    }
    // "Kill the app": a new PinManager on the same storage.
    PinManager restarted = newManager();
    assertEquals(5 * MINUTE, restarted.getPinLockoutMs());
    assertEquals(PinManager.Result.Status.LOCKED_OUT, restarted.verifyPin("52463".toCharArray()).status);
  }

  @Test
  public void reboot_restartsTheWait() {
    setUpCredentials();
    for (int i = 0; i < 7; i++) {
      mClock.advance(mPm.getPinLockoutMs());
      verify("11112");
    }
    mClock.advance(4 * MINUTE); // 1 min left
    mClock.reboot(30 * SECOND, 20 * SECOND); // elapsedRealtime is now smaller than the stored time
    PinManager afterBoot = newManager();
    assertEquals(5 * MINUTE, afterBoot.getPinLockoutMs()); // re-anchored: full wait again
    mClock.advance(4 * MINUTE);
    assertEquals(MINUTE, afterBoot.getPinLockoutMs());
  }

  @Test
  public void reboot_withLongUptime_isStillDetected() {
    setUpCredentials();
    for (int i = 0; i < 10; i++) {
      mClock.advance(mPm.getPinLockoutMs());
      verify("11112");
    }
    assertEquals(60 * MINUTE, mPm.getPinLockoutMs());
    // Rebooted and up for longer than the stored elapsed time, so elapsed did not go backwards;
    // the boot-time estimate changed, so the wait restarts instead of appearing to be over.
    mClock.reboot(MINUTE, mClock.elapsed + 2 * HOUR);
    assertEquals(60 * MINUTE, newManager().getPinLockoutMs());
  }

  @Test
  public void wallClockChange_canOnlyLengthenTheWait() {
    setUpCredentials();
    for (int i = 0; i < 9; i++) {
      mClock.advance(mPm.getPinLockoutMs());
      verify("11112");
    }
    mClock.advance(20 * MINUTE); // 10 min left of 30
    mClock.bootWallTime += 5 * HOUR; // user moves the date forward
    assertEquals(30 * MINUTE, mPm.getPinLockoutMs());
  }

  @Test
  public void changePin() {
    setUpCredentials();
    assertEquals(PinManager.Result.Status.WRONG, mPm.changePin("11112".toCharArray(), "31415".toCharArray()).status);
    assertTrue(verify("52463").isOk());
    assertTrue(mPm.changePin("52463".toCharArray(), "31415".toCharArray()).isOk());
    assertTrue(verify("31415").isOk());
    assertFalse(verify("52463").isOk());
    expectIae(() -> mPm.changePin("31415".toCharArray(), "11111".toCharArray()));
  }

  @Test
  public void changeSecurityQuestion() {
    setUpCredentials();
    mPm.changeSecurityQuestion("Street?", "Elm St.".toCharArray());
    assertEquals("Street?", mPm.getSecurityQuestion());
    assertFalse(answer("fluffy").isOk());
    assertTrue(answer("ELM st").isOk());
  }

  @Test
  public void answer_isNormalised() {
    setUpCredentials();
    assertTrue(answer("mr fluffy").isOk());
    assertTrue(answer(" MR-FLUFFY!").isOk());
    assertFalse(answer("fluffy").isOk());
  }

  @Test
  public void answerLockout_schedule() {
    setUpCredentials();
    long[] expectedWait = {0, 0, 0, 15 * MINUTE, HOUR, 4 * HOUR, 24 * HOUR, 24 * HOUR};
    for (int attempt = 1; attempt <= expectedWait.length; attempt++) {
      PinManager.Result r = answer("wrong");
      assertEquals("attempt " + attempt, PinManager.Result.Status.WRONG, r.status);
      assertEquals("attempt " + attempt, expectedWait[attempt - 1], r.waitMs);
      mClock.advance(r.waitMs);
    }
  }

  @Test
  public void answerLockout_isIndependentOfPinLockout() {
    setUpCredentials();
    for (int i = 0; i < 4; i++) answer("wrong");
    assertEquals(PinManager.Result.Status.LOCKED_OUT, answer("mr fluffy").status);
    assertEquals(0, mPm.getPinLockoutMs());
    assertTrue(verify("52463").isOk());
  }

  @Test
  public void resetPin_withValidToken() {
    setUpCredentials();
    for (int i = 0; i < 6; i++) {
      mClock.advance(mPm.getPinLockoutMs());
      verify("11112");
    }
    answer("nope");
    PinManager.Result r = answer("Mr Fluffy");
    assertTrue(r.isOk());
    assertNotNull(r.resetToken);
    assertTrue(mPm.resetPin(r.resetToken, "31415".toCharArray()));
    // Both counters cleared, new PIN works.
    assertEquals(0, mPm.getPinLockoutMs());
    assertEquals(-1, mStore.getLong("answer.fails", -1));
    assertTrue(verify("31415").isOk());
  }

  @Test
  public void resetToken_isSingleUse() {
    setUpCredentials();
    PinManager.ResetToken token = answer("mr fluffy").resetToken;
    assertNotNull(token);
    assertTrue(mPm.resetPin(token, "31415".toCharArray()));
    assertFalse(mPm.resetPin(token, "41526".toCharArray()));
    assertTrue(verify("31415").isOk());
  }

  @Test
  public void resetToken_expires() {
    setUpCredentials();
    PinManager.ResetToken token = answer("mr fluffy").resetToken;
    assertNotNull(token);
    mClock.advance(PinManager.RESET_TOKEN_VALIDITY_MS + 1);
    assertFalse(mPm.resetPin(token, "31415".toCharArray()));
    assertTrue(verify("52463").isOk());
  }

  @Test
  public void resetToken_supersededByNewerOne() {
    setUpCredentials();
    PinManager.ResetToken first = answer("mr fluffy").resetToken;
    PinManager.ResetToken second = answer("mr fluffy").resetToken;
    assertNotNull(first);
    assertNotNull(second);
    assertFalse(mPm.resetPin(first, "31415".toCharArray()));
    // The failed attempt used up the outstanding token too.
    assertFalse(mPm.resetPin(second, "31415".toCharArray()));
    assertTrue(verify("52463").isOk());
  }

  @Test
  public void resetToken_notValidInAnotherManager() {
    setUpCredentials();
    PinManager.ResetToken token = answer("mr fluffy").resetToken;
    assertNotNull(token);
    assertFalse(newManager().resetPin(token, "31415".toCharArray()));
  }

  @Test
  public void malformedRecord_isSetButNeverVerifies() {
    mStore.values.put(PinManager.KEY_PIN, "v1:pbkdf2-sha1:corrupt");
    mStore.values.put(PinManager.KEY_QUESTION, "First pet?");
    mStore.values.put(PinManager.KEY_ANSWER,
        new CredentialHasher(new SecureRandom(), 1_000).hash("fluffy".toCharArray()));
    assertTrue(mPm.isPinSet()); // never falls back to setup
    PinManager.Result r = verify("52463");
    assertEquals(PinManager.Result.Status.WRONG, r.status);
    assertEquals(1, mStore.getLong("pin.fails", 0)); // counted
    // Recovery still works.
    PinManager.ResetToken token = answer("Fluffy").resetToken;
    assertNotNull(token);
    assertTrue(mPm.resetPin(token, "31415".toCharArray()));
    assertTrue(verify("31415").isOk());
  }

  @Test
  public void oldIterationCount_isUpgradedOnSuccess() {
    mStore.values.put(PinManager.KEY_PIN,
        new CredentialHasher(new SecureRandom(), 10).hash("52463".toCharArray()));
    assertTrue(verify("52463").isOk());
    String upgraded = mStore.getString(PinManager.KEY_PIN);
    assertNotNull(upgraded);
    assertTrue(upgraded.startsWith("v1:pbkdf2-sha1:1000:"));
    assertTrue(verify("52463").isOk());
  }

  @Test
  public void failedCommitOfCounter_throwsWithoutChecking() {
    setUpCredentials();
    mStore.failCommits = true;
    try {
      verify("52463");
      fail("checked a PIN without recording the attempt");
    } catch (IllegalStateException expected) {
      // ok
    }
  }

  private static void expectIae(Runnable r) {
    try {
      r.run();
      fail("expected IllegalArgumentException");
    } catch (IllegalArgumentException expected) {
      // ok
    }
  }
}
