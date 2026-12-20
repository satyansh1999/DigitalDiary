package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Salted, slow hashing of the PIN and the security answer (pure Java: no Android imports, so it
 * is unit-tested on the JVM by {@code CredentialHasherTest}).
 *
 * <h2>Record format</h2>
 * A hashed secret is stored as one ASCII string:
 * <pre>
 *   v1:pbkdf2-sha1:&lt;iterations&gt;:&lt;saltHex&gt;:&lt;hashHex&gt;
 *   e.g. v1:pbkdf2-sha1:100000:0f1e...(32 hex chars):9a8b...(40 hex chars)
 * </pre>
 * <ul>
 *   <li>KDF: PBKDF2 with HMAC-SHA1 ({@code SecretKeyFactory "PBKDF2WithHmacSHA1"}), which exists on
 *       every Android version this app supports (API 21+) and on the desktop JDK. The secret's
 *       characters are encoded as UTF-8 by the provider.</li>
 *   <li>Output length 20 bytes (one SHA-1 block: asking for more only makes the defender do more
 *       work, not an attacker).</li>
 *   <li>Salt: 16 random bytes from {@link SecureRandom}, one per record.</li>
 *   <li>Hex rather than Base64 because {@code java.util.Base64} needs API 26.</li>
 * </ul>
 * The iteration count is stored in the record, so it can be raised later: {@link #verify} reports
 * {@link Verification#MATCH_NEEDS_REHASH} for records below {@link #getIterations()} and
 * {@link PinManager} then stores a fresh record.
 *
 * <p>Secrets are passed as {@code char[]} so callers can wipe them ({@link Arrays#fill}) after use;
 * this class wipes its own copies but never the caller's array.
 */
public final class CredentialHasher {

  /** Iterations for new records. About 0.1-0.4 s on a mid-range phone; see docs/SECURITY.md. */
  public static final int DEFAULT_ITERATIONS = 100_000;
  /** Records claiming more iterations than this are treated as malformed (denial-of-service guard). */
  static final int MAX_ITERATIONS = 10_000_000;
  static final int SALT_BYTES = 16;
  /** PBKDF2 output length in bytes (dkLen). */
  static final int HASH_BYTES = 20;

  private static final String PREFIX = "v1";
  private static final String ALGORITHM_NAME = "pbkdf2-sha1";
  private static final String JCA_ALGORITHM = "PBKDF2WithHmacSHA1";

  /** Result of {@link #verify}. */
  public enum Verification {
    /** The secret matches. */
    MATCH,
    /** The secret matches, but the record uses fewer iterations than this hasher; store a new one. */
    MATCH_NEEDS_REHASH,
    /** The secret does not match (or is empty). */
    NO_MATCH,
    /** The stored record cannot be parsed. Treated as a failed attempt by {@link PinManager}. */
    MALFORMED
  }

  private final SecureRandom mRandom;
  private final int mIterations;

  /** Production hasher: {@link #DEFAULT_ITERATIONS}, system {@link SecureRandom}. */
  public CredentialHasher() {
    this(new SecureRandom(), DEFAULT_ITERATIONS);
  }

  /** Tests use a low iteration count to keep the suite fast. */
  @VisibleForTesting
  CredentialHasher(@NonNull SecureRandom random, int iterations) {
    if (iterations < 1 || iterations > MAX_ITERATIONS) {
      throw new IllegalArgumentException("iterations out of range: " + iterations);
    }
    mRandom = random;
    mIterations = iterations;
  }

  /** @return the iteration count used for new records. */
  public int getIterations() {
    return mIterations;
  }

  /**
   * Hashes {@code secret} with a new random salt.
   *
   * @return the record string (see class docs). Does not modify {@code secret}.
   */
  @NonNull
  public String hash(@NonNull char[] secret) {
    if (secret.length == 0) throw new IllegalArgumentException("empty secret");
    byte[] salt = new byte[SALT_BYTES];
    mRandom.nextBytes(salt);
    byte[] hash = pbkdf2(secret, salt, mIterations, HASH_BYTES);
    String record = PREFIX + ":" + ALGORITHM_NAME + ":" + mIterations + ":" + toHex(salt) + ":"
        + toHex(hash);
    Arrays.fill(hash, (byte) 0);
    return record;
  }

  /**
   * Checks {@code secret} against a stored record, comparing in constant time.
   * Does not modify {@code secret}.
   */
  @NonNull
  public Verification verify(@NonNull char[] secret, @Nullable String record) {
    Record parsed = Record.parse(record);
    if (parsed == null) return Verification.MALFORMED;
    if (secret.length == 0) return Verification.NO_MATCH;
    byte[] actual = pbkdf2(secret, parsed.salt, parsed.iterations, parsed.hash.length);
    boolean match = constantTimeEquals(actual, parsed.hash);
    Arrays.fill(actual, (byte) 0);
    if (!match) return Verification.NO_MATCH;
    return parsed.iterations < mIterations ? Verification.MATCH_NEEDS_REHASH : Verification.MATCH;
  }

  /** A parsed record. Package-private for tests. */
  static final class Record {
    final int iterations;
    final byte[] salt;
    final byte[] hash;

    private Record(int iterations, byte[] salt, byte[] hash) {
      this.iterations = iterations;
      this.salt = salt;
      this.hash = hash;
    }

    /** @return the parsed record, or {@code null} if it is missing or malformed in any way. */
    @Nullable
    static Record parse(@Nullable String record) {
      if (record == null) return null;
      String[] parts = record.split(":", -1);
      if (parts.length != 5 || !PREFIX.equals(parts[0]) || !ALGORITHM_NAME.equals(parts[1])) {
        return null;
      }
      try {
        // Only plain decimal digits: Integer.parseInt would also accept "+5" or "-5".
        if (parts[2].isEmpty() || parts[2].length() > 9 || !parts[2].matches("[0-9]+")) return null;
        int iterations = Integer.parseInt(parts[2]);
        if (iterations < 1 || iterations > MAX_ITERATIONS) return null;
        byte[] salt = fromHex(parts[3]);
        byte[] hash = fromHex(parts[4]);
        if (salt.length != SALT_BYTES || hash.length != HASH_BYTES) return null;
        return new Record(iterations, salt, hash);
      } catch (IllegalArgumentException e) {
        return null;
      }
    }
  }

  /**
   * PBKDF2-HMAC-SHA1 (RFC 8018), via the platform provider.
   *
   * @param secret     password characters; encoded as UTF-8 by the provider. Not modified.
   * @param dkLenBytes output length in bytes
   */
  @NonNull
  static byte[] pbkdf2(@NonNull char[] secret, @NonNull byte[] salt, int iterations, int dkLenBytes) {
    PBEKeySpec spec = new PBEKeySpec(secret, salt, iterations, dkLenBytes * 8);
    try {
      SecretKeyFactory factory = SecretKeyFactory.getInstance(JCA_ALGORITHM);
      return factory.generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      // PBKDF2WithHmacSHA1 is guaranteed on Android API 10+ and on every JDK 8+.
      throw new IllegalStateException("PBKDF2WithHmacSHA1 unavailable", e);
    } finally {
      spec.clearPassword(); // wipes the spec's internal copy
    }
  }

  /**
   * Compares two arrays in time that depends only on their lengths, not on where they differ,
   * so response timing does not reveal how much of a guess was right.
   */
  static boolean constantTimeEquals(@Nullable byte[] a, @Nullable byte[] b) {
    if (a == null || b == null || a.length != b.length) return false;
    int diff = 0;
    for (int i = 0; i < a.length; i++) {
      diff |= a[i] ^ b[i];
    }
    return diff == 0;
  }

  /** Constant-time comparison of two char arrays (used to compare PIN entries in memory). */
  static boolean constantTimeEquals(@Nullable char[] a, @Nullable char[] b) {
    if (a == null || b == null || a.length != b.length) return false;
    int diff = 0;
    for (int i = 0; i < a.length; i++) {
      diff |= a[i] ^ b[i];
    }
    return diff == 0;
  }

  /**
   * Canonical form of a security answer, so "Fluffy!", " fluffy" and "FLUFFY" all match:
   * Unicode NFKC normalisation (e.g. full-width letters become ASCII), lower case with
   * {@link Locale#ROOT} (so the device language does not matter, e.g. Turkish dotless i), then
   * only letters and digits are kept (spaces, punctuation and symbols are dropped).
   *
   * <p>Note: the intermediate {@link String}s cannot be wiped; only the returned array can.
   *
   * @return the normalised characters; may be empty
   */
  @NonNull
  public static char[] normalizeAnswer(@NonNull CharSequence answer) {
    String lower = Normalizer.normalize(answer, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    StringBuilder out = new StringBuilder(lower.length());
    for (int i = 0; i < lower.length(); ) {
      int cp = lower.codePointAt(i);
      if (Character.isLetterOrDigit(cp)) out.appendCodePoint(cp);
      i += Character.charCount(cp);
    }
    char[] result = new char[out.length()];
    out.getChars(0, out.length(), result, 0);
    // Overwrite the builder's buffer as far as we can.
    for (int i = 0; i < out.length(); i++) out.setCharAt(i, '\0');
    return result;
  }

  /** Lower-case hex. */
  @NonNull
  static String toHex(@NonNull byte[] bytes) {
    char[] digits = "0123456789abcdef".toCharArray();
    char[] out = new char[bytes.length * 2];
    for (int i = 0; i < bytes.length; i++) {
      out[2 * i] = digits[(bytes[i] >> 4) & 0xF];
      out[2 * i + 1] = digits[bytes[i] & 0xF];
    }
    return new String(out);
  }

  /**
   * Parses hex (either case).
   *
   * @throws IllegalArgumentException on odd length or a non-hex character
   */
  @NonNull
  static byte[] fromHex(@NonNull String hex) {
    if (hex.length() % 2 != 0) throw new IllegalArgumentException("odd hex length");
    byte[] out = new byte[hex.length() / 2];
    for (int i = 0; i < out.length; i++) {
      int hi = hexValue(hex.charAt(2 * i));
      int lo = hexValue(hex.charAt(2 * i + 1));
      out[i] = (byte) ((hi << 4) | lo);
    }
    return out;
  }

  /** ASCII-only (Character.digit would also accept e.g. full-width or Arabic-Indic digits). */
  private static int hexValue(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    throw new IllegalArgumentException("not hex");
  }
}
