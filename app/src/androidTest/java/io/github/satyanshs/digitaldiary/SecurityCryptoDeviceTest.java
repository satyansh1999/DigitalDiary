package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.StandardCharsets;

/**
 * Runs the security crypto on a real Android runtime (Conscrypt/BoringSSL rather than the JVM's
 * providers that the unit tests use):
 * <ul>
 *   <li>PBKDF2-HMAC-SHA1 matches the RFC 6070 test vectors;</li>
 *   <li>the golden {@code .ddbackup} file from {@code BackupCryptoTest} decrypts;</li>
 *   <li>logs how long the real iteration counts take (tag {@value #TAG}), to check the
 *       defaults stay usable on slow phones. Nothing is asserted about time.</li>
 * </ul>
 */
@RunWith(AndroidJUnit4.class)
public class SecurityCryptoDeviceTest {

  private static final String TAG = "SecurityCryptoTiming";

  /** Same vector as BackupCryptoTest: "hello, diary ☃", password "correct horse battery". */
  private static final String GOLDEN_HEX =
      "44444241434b555001010101000003e8000102030405060708090a0b0c0d0e0f"
          + "a0a1a2a3a4a5a6a7a8a9aaabfb4dfc18060563b43df561cf5952fcff6d70e8ea"
          + "40e020b7703f2a241e2d36b6de9700fda39ef6eb2c871b3c68652123";

  @Test
  public void pbkdf2_rfc6070Vectors() {
    byte[] salt = "salt".getBytes(StandardCharsets.US_ASCII);
    assertEquals("0c60c80f961f0e71f3a9b524af6012062fe037a6",
        CredentialHasher.toHex(CredentialHasher.pbkdf2("password".toCharArray(), salt, 1, 20)));
    assertEquals("4b007901b765489abead49d926f721d065a429c1",
        CredentialHasher.toHex(CredentialHasher.pbkdf2("password".toCharArray(), salt, 4096, 20)));
  }

  @Test
  public void goldenBackup_decrypts() throws Exception {
    BackupCrypto.Opened opened = BackupCrypto.open(CredentialHasher.fromHex(GOLDEN_HEX),
        "correct horse battery".toCharArray());
    assertArrayEquals("hello, diary ☃".getBytes(StandardCharsets.UTF_8), opened.payload);
  }

  @Test
  public void logTimings() {
    byte[] salt = new byte[16];

    long start = SystemClock.elapsedRealtime();
    CredentialHasher.pbkdf2("52463".toCharArray(), salt, CredentialHasher.DEFAULT_ITERATIONS, 20);
    long pinMs = SystemClock.elapsedRealtime() - start;

    start = SystemClock.elapsedRealtime();
    BackupCrypto.deriveKeys("correct horse battery".toCharArray(), salt,
        BackupCrypto.DEFAULT_ITERATIONS);
    long backupMs = SystemClock.elapsedRealtime() - start;

    Log.i(TAG, "PIN hash (" + CredentialHasher.DEFAULT_ITERATIONS + " iterations): " + pinMs
        + " ms; backup key (" + BackupCrypto.DEFAULT_ITERATIONS + " iterations): " + backupMs
        + " ms");
  }
}
