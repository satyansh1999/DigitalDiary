package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * JVM tests for the {@code .ddbackup} v1 container ({@link BackupCrypto}). Uses low iteration
 * counts to stay fast; the golden vector pins the exact format so files written today keep
 * decrypting in future versions.
 */
public class BackupCryptoTest {

  private static final int FAST = 1_000;
  private static final char[] PASSWORD = "correct horse battery".toCharArray();
  private static final byte[] PAYLOAD = "hello, diary ☃".getBytes(StandardCharsets.UTF_8);

  /**
   * A v1 file made with {@code seal(PAYLOAD, "correct horse battery", 1000, salt 00..0f,
   * nonce a0..ab, FLAG_GZIP)}. The payload is not really gzip here; BackupCrypto doesn't care.
   * It was also checked independently with Python (hashlib.pbkdf2_hmac, hmac, AESGCM) following
   * docs/SECURITY.md. NEVER regenerate this: if it stops decrypting, the format (or key derivation) changed and
   * existing users' backups would no longer open.
   */
  private static final String GOLDEN_HEX =
      "44444241434b555001010101000003e8000102030405060708090a0b0c0d0e0f"
      + "a0a1a2a3a4a5a6a7a8a9aaabfb4dfc18060563b43df561cf5952fcff6d70e8ea"
      + "40e020b7703f2a241e2d36b6de9700fda39ef6eb2c871b3c68652123";

  private static byte[] seq(int start, int length) {
    byte[] b = new byte[length];
    for (int i = 0; i < length; i++) b[i] = (byte) (start + i);
    return b;
  }

  private static byte[] sealFast(byte[] payload, char[] password) {
    return BackupCrypto.seal(payload, password, FAST).file;
  }

  private static BackupException.Reason openReason(byte[] file, char[] password) {
    try {
      BackupCrypto.open(file, password);
      fail("opened");
      return null;
    } catch (BackupException e) {
      return e.getReason();
    }
  }

  @Test
  public void roundTrip() throws Exception {
    BackupCrypto.Sealed sealed = BackupCrypto.seal(PAYLOAD, PASSWORD, FAST);
    byte[] file = sealed.file;
    assertTrue(BackupCrypto.hasMagic(file));
    assertEquals(BackupCrypto.HEADER_LENGTH + PAYLOAD.length + BackupCrypto.TAG_LENGTH, file.length);
    BackupCrypto.Opened opened = BackupCrypto.open(file, PASSWORD);
    assertArrayEquals(PAYLOAD, opened.payload);
    assertTrue(opened.gzip);
    // Also with the keys returned by seal (export verification path).
    assertArrayEquals(PAYLOAD, BackupCrypto.open(file, sealed.keys).payload);
  }

  @Test
  public void roundTrip_emptyPayloadAndUnicodePassword() throws Exception {
    char[] pw = "pässwörd 🔒 密码".toCharArray();
    byte[] file = sealFast(new byte[0], pw);
    assertEquals(0, BackupCrypto.open(file, pw).payload.length);
  }

  @Test
  public void password_isNfcNormalised() throws Exception {
    byte[] file = sealFast(PAYLOAD, "José-secret".toCharArray());      // composed é
    assertArrayEquals(PAYLOAD, BackupCrypto.open(file, "José-secret".toCharArray()).payload); // e + accent
  }

  @Test
  public void headerLayout() {
    byte[] salt = seq(0, 16);
    byte[] nonce = seq(0xA0, 12);
    byte[] file = BackupCrypto.seal(PAYLOAD, PASSWORD, 123_456, salt, nonce, BackupCrypto.FLAG_GZIP).file;
    assertArrayEquals("DDBACKUP".getBytes(StandardCharsets.US_ASCII), Arrays.copyOf(file, 8));
    assertEquals(1, file[8]);                          // version
    assertEquals(1, file[9]);                          // flags: gzip
    assertEquals(1, file[10]);                         // KDF
    assertEquals(1, file[11]);                         // cipher
    assertEquals(123_456, ByteBuffer.wrap(file, 12, 4).getInt()); // iterations, big-endian
    assertArrayEquals(salt, Arrays.copyOfRange(file, 16, 32));
    assertArrayEquals(nonce, Arrays.copyOfRange(file, 32, 44));
  }

  @Test
  public void golden_decryptsForever() throws Exception {
    byte[] file = CredentialHasher.fromHex(GOLDEN_HEX);
    BackupCrypto.Opened opened = BackupCrypto.open(file, PASSWORD);
    assertArrayEquals(PAYLOAD, opened.payload);
    // And seal is deterministic for fixed inputs.
    byte[] again = BackupCrypto.seal(PAYLOAD, PASSWORD, FAST, seq(0, 16), seq(0xA0, 12),
        BackupCrypto.FLAG_GZIP).file;
    assertEquals(GOLDEN_HEX, CredentialHasher.toHex(again));
  }

  @Test
  public void wrongPassword() {
    byte[] file = sealFast(PAYLOAD, PASSWORD);
    assertEquals(BackupException.Reason.WRONG_PASSWORD, openReason(file, "correct horse batterY".toCharArray()));
  }

  @Test
  public void tamperedCiphertextOrTag_isDamaged() {
    byte[] file = sealFast(PAYLOAD, PASSWORD);
    byte[] ct = file.clone();
    ct[BackupCrypto.HEADER_LENGTH + 2] ^= 1;
    assertEquals(BackupException.Reason.DAMAGED, openReason(ct, PASSWORD));
    byte[] tag = file.clone();
    tag[tag.length - 1] ^= 1;
    assertEquals(BackupException.Reason.DAMAGED, openReason(tag, PASSWORD));
  }

  @Test
  public void tamperedNonce_isDamaged() {
    byte[] file = sealFast(PAYLOAD, PASSWORD);
    file[33] ^= 1;
    assertEquals(BackupException.Reason.DAMAGED, openReason(file, PASSWORD));
  }

  @Test
  public void tamperedSaltCheckOrIterations_readsAsWrongPassword() {
    byte[] file = sealFast(PAYLOAD, PASSWORD);
    byte[] salt = file.clone();
    salt[20] ^= 1;
    assertEquals(BackupException.Reason.WRONG_PASSWORD, openReason(salt, PASSWORD));
    byte[] check = file.clone();
    check[50] ^= 1;
    assertEquals(BackupException.Reason.WRONG_PASSWORD, openReason(check, PASSWORD));
    byte[] iterations = file.clone();
    iterations[15] ^= 1; // 1000 -> 1001
    assertEquals(BackupException.Reason.WRONG_PASSWORD, openReason(iterations, PASSWORD));
  }

  @Test
  public void newerVersionOrUnknownAlgorithms_areUnsupported() {
    byte[] file = sealFast(PAYLOAD, PASSWORD);
    for (int offset : new int[]{8, 10, 11}) {
      byte[] copy = file.clone();
      copy[offset] = 2;
      assertEquals("offset " + offset, BackupException.Reason.UNSUPPORTED_VERSION, openReason(copy, PASSWORD));
    }
    byte[] flags = file.clone();
    flags[9] = 0x03; // unknown bit 1
    assertEquals(BackupException.Reason.UNSUPPORTED_VERSION, openReason(flags, PASSWORD));
    // A newer version is reported as such even if its header is shorter than v1's.
    byte[] shortV2 = Arrays.copyOf(file, 12);
    shortV2[8] = 2;
    assertEquals(BackupException.Reason.UNSUPPORTED_VERSION, openReason(shortV2, PASSWORD));
  }

  @Test
  public void flagsWithoutGzip_areAccepted() throws Exception {
    byte[] file = BackupCrypto.seal(PAYLOAD, PASSWORD, FAST, seq(0, 16), seq(0, 12), 0).file;
    BackupCrypto.Opened opened = BackupCrypto.open(file, PASSWORD);
    assertFalse(opened.gzip);
    assertArrayEquals(PAYLOAD, opened.payload);
  }

  @Test
  public void truncations() {
    byte[] file = sealFast(PAYLOAD, PASSWORD);
    assertEquals(BackupException.Reason.NOT_A_BACKUP, openReason(Arrays.copyOf(file, 5), PASSWORD));
    assertEquals(BackupException.Reason.DAMAGED, openReason(Arrays.copyOf(file, 8), PASSWORD));
    assertEquals(BackupException.Reason.DAMAGED, openReason(Arrays.copyOf(file, 40), PASSWORD));
    assertEquals(BackupException.Reason.DAMAGED,
        openReason(Arrays.copyOf(file, BackupCrypto.HEADER_LENGTH + 15), PASSWORD));
    assertEquals(BackupException.Reason.DAMAGED, openReason(Arrays.copyOf(file, file.length - 1), PASSWORD));
    byte[] longer = Arrays.copyOf(file, file.length + 1);
    assertEquals(BackupException.Reason.DAMAGED, openReason(longer, PASSWORD));
  }

  @Test
  public void badIterationCounts_areRejectedBeforeDerivingKeys() {
    byte[] file = sealFast(PAYLOAD, PASSWORD);
    byte[] zero = file.clone();
    ByteBuffer.wrap(zero).putInt(12, 0);
    assertEquals(BackupException.Reason.DAMAGED, openReason(zero, PASSWORD));
    byte[] huge = file.clone();
    ByteBuffer.wrap(huge).putInt(12, 20_000_001);
    assertEquals(BackupException.Reason.DAMAGED, openReason(huge, PASSWORD));
    byte[] negative = file.clone();
    ByteBuffer.wrap(negative).putInt(12, -1); // 4294967295 unsigned
    assertEquals(BackupException.Reason.DAMAGED, openReason(negative, PASSWORD));
  }

  @Test
  public void notABackup() {
    assertFalse(BackupCrypto.hasMagic("day,month".getBytes(StandardCharsets.US_ASCII)));
    assertEquals(BackupException.Reason.NOT_A_BACKUP,
        openReason("DDBACKUQ-and-more-bytes".getBytes(StandardCharsets.US_ASCII), PASSWORD));
  }

  @Test
  public void eachExport_usesFreshSaltAndNonce() {
    byte[] a = sealFast(PAYLOAD, PASSWORD);
    byte[] b = sealFast(PAYLOAD, PASSWORD);
    assertFalse(Arrays.equals(Arrays.copyOfRange(a, 16, 44), Arrays.copyOfRange(b, 16, 44)));
  }

  @Test
  public void seal_rejectsBadParameters() {
    try {
      BackupCrypto.seal(PAYLOAD, PASSWORD, 0);
      fail();
    } catch (IllegalArgumentException expected) {
      // ok
    }
    try {
      BackupCrypto.seal(PAYLOAD, PASSWORD, FAST, new byte[15], new byte[12], 1);
      fail();
    } catch (IllegalArgumentException expected) {
      // ok
    }
  }

  @Test
  public void keysWipe() {
    BackupCrypto.Sealed sealed = BackupCrypto.seal(PAYLOAD, PASSWORD, FAST);
    sealed.keys.wipe();
    assertArrayEquals(new byte[32], sealed.keys.encKey);
    assertArrayEquals(new byte[16], sealed.keys.check);
  }
}
