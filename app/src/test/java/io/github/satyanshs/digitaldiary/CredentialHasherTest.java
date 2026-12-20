package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/** JVM tests for {@link CredentialHasher}: PBKDF2 vectors, record format, normalisation. */
public class CredentialHasherTest {

  private static final int FAST = 1_000;

  private static String pbkdf2Hex(String password, String salt, int iterations) {
    return CredentialHasher.toHex(CredentialHasher.pbkdf2(password.toCharArray(),
        salt.getBytes(StandardCharsets.US_ASCII), iterations, 20));
  }

  // RFC 6070 test vectors for PBKDF2-HMAC-SHA1.
  @Test
  public void pbkdf2_rfc6070_c1() {
    assertEquals("0c60c80f961f0e71f3a9b524af6012062fe037a6", pbkdf2Hex("password", "salt", 1));
  }

  @Test
  public void pbkdf2_rfc6070_c2() {
    assertEquals("ea6c014dc72d6f8ccd1ed92ace1d41f0d8de8957", pbkdf2Hex("password", "salt", 2));
  }

  @Test
  public void pbkdf2_rfc6070_c4096() {
    assertEquals("4b007901b765489abead49d926f721d065a429c1", pbkdf2Hex("password", "salt", 4096));
  }

  @Test
  public void hashThenVerify_roundTrips() {
    CredentialHasher hasher = new CredentialHasher(new SecureRandom(), FAST);
    String record = hasher.hash("52463".toCharArray());
    assertTrue(record.startsWith("v1:pbkdf2-sha1:1000:"));
    String[] parts = record.split(":");
    assertEquals(32, parts[3].length());
    assertEquals(40, parts[4].length());
    assertEquals(CredentialHasher.Verification.MATCH, hasher.verify("52463".toCharArray(), record));
    assertEquals(CredentialHasher.Verification.NO_MATCH, hasher.verify("52464".toCharArray(), record));
    assertEquals(CredentialHasher.Verification.NO_MATCH, hasher.verify(new char[0], record));
  }

  @Test
  public void hash_usesFreshSaltEachTime() {
    CredentialHasher hasher = new CredentialHasher(new SecureRandom(), FAST);
    assertNotEquals(hasher.hash("12121".toCharArray()), hasher.hash("12121".toCharArray()));
  }

  @Test
  public void verify_lowerIterationRecord_needsRehash() {
    String old = new CredentialHasher(new SecureRandom(), 500).hash("31415".toCharArray());
    CredentialHasher current = new CredentialHasher(new SecureRandom(), FAST);
    assertEquals(CredentialHasher.Verification.MATCH_NEEDS_REHASH, current.verify("31415".toCharArray(), old));
    assertEquals(CredentialHasher.Verification.NO_MATCH, current.verify("31416".toCharArray(), old));
  }

  @Test
  public void verify_doesNotModifyCallerArray() {
    CredentialHasher hasher = new CredentialHasher(new SecureRandom(), FAST);
    char[] pin = "52463".toCharArray();
    String record = hasher.hash(pin);
    hasher.verify(pin, record);
    assertArrayEquals("52463".toCharArray(), pin);
  }

  @Test
  public void malformedRecords_areRejected() {
    CredentialHasher hasher = new CredentialHasher(new SecureRandom(), FAST);
    String good = hasher.hash("52463".toCharArray());
    String[] p = good.split(":");
    String[] bad = {
        null,
        "",
        "garbage",
        "v2:" + good.substring(3),
        "v1:pbkdf2-sha256:" + p[2] + ":" + p[3] + ":" + p[4],
        "v1:pbkdf2-sha1:0:" + p[3] + ":" + p[4],
        "v1:pbkdf2-sha1:-5:" + p[3] + ":" + p[4],
        "v1:pbkdf2-sha1:+5:" + p[3] + ":" + p[4],
        "v1:pbkdf2-sha1:99999999999:" + p[3] + ":" + p[4],
        "v1:pbkdf2-sha1:" + p[2] + ":" + p[3].substring(2) + ":" + p[4],
        "v1:pbkdf2-sha1:" + p[2] + ":" + p[3] + ":" + p[4] + "00",
        "v1:pbkdf2-sha1:" + p[2] + ":" + p[3].replace(p[3].charAt(0), 'z') + ":" + p[4],
        good + ":extra",
    };
    for (String record : bad) {
      assertNull("parsed: " + record, CredentialHasher.Record.parse(record));
      assertEquals(record, CredentialHasher.Verification.MALFORMED,
          hasher.verify("52463".toCharArray(), record));
    }
  }

  @Test
  public void record_acceptsUpperCaseHex() {
    CredentialHasher hasher = new CredentialHasher(new SecureRandom(), FAST);
    String record = hasher.hash("52463".toCharArray());
    String[] p = record.split(":");
    String upper = p[0] + ":" + p[1] + ":" + p[2] + ":" + p[3].toUpperCase() + ":" + p[4].toUpperCase();
    assertEquals(CredentialHasher.Verification.MATCH, hasher.verify("52463".toCharArray(), upper));
  }

  @Test
  public void constantTimeEquals_bytes() {
    assertTrue(CredentialHasher.constantTimeEquals(new byte[]{1, 2, 3}, new byte[]{1, 2, 3}));
    assertFalse(CredentialHasher.constantTimeEquals(new byte[]{1, 2, 3}, new byte[]{1, 2, 4}));
    assertFalse(CredentialHasher.constantTimeEquals(new byte[]{1, 2, 3}, new byte[]{1, 2}));
    assertFalse(CredentialHasher.constantTimeEquals((byte[]) null, new byte[0]));
    assertTrue(CredentialHasher.constantTimeEquals(new byte[0], new byte[0]));
  }

  @Test
  public void constantTimeEquals_chars() {
    assertTrue(CredentialHasher.constantTimeEquals("123".toCharArray(), "123".toCharArray()));
    assertFalse(CredentialHasher.constantTimeEquals("123".toCharArray(), "124".toCharArray()));
    assertFalse(CredentialHasher.constantTimeEquals("123".toCharArray(), "1234".toCharArray()));
    assertFalse(CredentialHasher.constantTimeEquals("123".toCharArray(), (char[]) null));
  }

  @Test
  public void normalizeAnswer_ignoresCaseSpacesAndPunctuation() {
    assertEquals("fluffy", new String(CredentialHasher.normalizeAnswer("  Fluffy!! ")));
    assertEquals("mrfluffy2", new String(CredentialHasher.normalizeAnswer("Mr. Fluffy-2")));
    assertEquals("oconnorst", new String(CredentialHasher.normalizeAnswer("O'Connor St.")));
    assertEquals("", new String(CredentialHasher.normalizeAnswer("?! -")));
  }

  @Test
  public void normalizeAnswer_unicode() {
    // NFKC: full-width letters become ASCII; ligature "ﬁ" becomes "fi".
    assertEquals("abc", new String(CredentialHasher.normalizeAnswer("ＡＢＣ")));
    assertEquals("fido", new String(CredentialHasher.normalizeAnswer("ﬁdo")));
    // Composed and decomposed accents normalise to the same thing.
    assertEquals(new String(CredentialHasher.normalizeAnswer("José")),
        new String(CredentialHasher.normalizeAnswer("José")));
    // Locale.ROOT lower-casing (no Turkish dotless i surprises).
    assertEquals("istanbul", new String(CredentialHasher.normalizeAnswer("ISTANBUL")));
    // Non-Latin letters are kept.
    assertEquals("пушок", new String(CredentialHasher.normalizeAnswer("Пушок!")));
  }

  @Test
  public void hex_roundTripAndRejectsNonAscii() {
    byte[] bytes = {0, 1, (byte) 0xAB, (byte) 0xFF, 0x7F};
    assertEquals("0001abff7f", CredentialHasher.toHex(bytes));
    assertArrayEquals(bytes, CredentialHasher.fromHex("0001ABff7f"));
    try {
      CredentialHasher.fromHex("０１"); // full-width digits
      throw new AssertionError("accepted full-width digits");
    } catch (IllegalArgumentException expected) {
      // ok
    }
  }
}
