package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Password-based encryption of backup files: the {@code .ddbackup} container, format version 1
 * (pure Java, unit-tested by {@code BackupCryptoTest}; full layout in docs/SECURITY.md).
 *
 * <pre>
 * offset size  field
 *      0    8  magic "DDBACKUP" (ASCII)
 *      8    1  format version = 0x01
 *      9    1  flags: bit 0 = payload is gzip-compressed (always set by this version);
 *              any other bit set = unsupported
 *     10    1  KDF id = 0x01: PBKDF2-HMAC-SHA1, dkLen 20
 *     11    1  cipher id = 0x01: AES-256-GCM, 12-byte nonce, 128-bit tag
 *     12    4  PBKDF2 iterations, unsigned big-endian (1 .. 20,000,000)
 *     16   16  salt
 *     32   12  nonce
 *     44   16  key-check value
 *     60    n  ciphertext followed by the 16-byte GCM tag
 * </pre>
 * The whole 60-byte header is the GCM additional authenticated data, so changing any header byte
 * makes decryption fail.
 *
 * <h2>Keys</h2>
 * <pre>
 *   master = PBKDF2-HMAC-SHA1(NFC(password) as UTF-8, salt, iterations, 20 bytes)
 *   encKey = HMAC-SHA256(master, "DigitalDiary backup v1 enc"   || 0x01)        (32 bytes, AES-256)
 *   check  = HMAC-SHA256(master, "DigitalDiary backup v1 check" || 0x01)[0..16)
 * </pre>
 * The check value lets import say "wrong password" (check differs) instead of "damaged file"
 * (check matches but GCM authentication fails). It is only a hint: a damaged salt, iteration
 * count or check field also reads as "wrong password". It does not help an attacker, who can
 * test guesses against GCM just as cheaply.
 *
 * <p>The password is NFC-normalised first so the same visible password typed on different
 * keyboards (composed vs. decomposed accents) derives the same key.
 *
 * <p>Everything is done in memory with a single {@code doFinal} (no {@code CipherInputStream},
 * whose GCM handling differs between Android versions); {@link BackupFiles} caps the sizes.
 */
public final class BackupCrypto {

  static final byte[] MAGIC = "DDBACKUP".getBytes(StandardCharsets.US_ASCII);
  static final int FORMAT_VERSION = 1;
  static final int FLAG_GZIP = 0x01;
  static final int KNOWN_FLAGS = FLAG_GZIP;
  static final int KDF_PBKDF2_HMAC_SHA1 = 1;
  static final int CIPHER_AES_256_GCM = 1;

  static final int SALT_LENGTH = 16;
  static final int NONCE_LENGTH = 12;
  static final int CHECK_LENGTH = 16;
  static final int TAG_LENGTH = 16;
  static final int HEADER_LENGTH = 60;
  static final int MASTER_KEY_LENGTH = 20;

  /** PBKDF2 iterations for new backups (about 1-3 s on a phone; see docs/SECURITY.md). */
  public static final int DEFAULT_ITERATIONS = 600_000;
  /** Larger counts are rejected as damaged: they would hang the import. */
  static final long MAX_ITERATIONS = 20_000_000L;

  private static final int OFF_VERSION = 8;
  private static final int OFF_FLAGS = 9;
  private static final int OFF_KDF = 10;
  private static final int OFF_CIPHER = 11;
  private static final int OFF_ITERATIONS = 12;
  private static final int OFF_SALT = 16;
  private static final int OFF_NONCE = 32;
  private static final int OFF_CHECK = 44;

  private static final byte[] INFO_ENC = info("DigitalDiary backup v1 enc");
  private static final byte[] INFO_CHECK = info("DigitalDiary backup v1 check");

  private static final SecureRandom RANDOM = new SecureRandom();

  private BackupCrypto() {}

  /** Keys derived from a password and a file's salt. Call {@link #wipe()} when done. */
  public static final class Keys {
    final byte[] encKey;
    final byte[] check;

    Keys(byte[] encKey, byte[] check) {
      this.encKey = encKey;
      this.check = check;
    }

    /** Overwrites the key material. */
    public void wipe() {
      Arrays.fill(encKey, (byte) 0);
      Arrays.fill(check, (byte) 0);
    }
  }

  /** An encrypted file plus the keys used, so the caller can verify what was written. */
  public static final class Sealed {
    @NonNull public final byte[] file;
    @NonNull public final Keys keys;

    Sealed(@NonNull byte[] file, @NonNull Keys keys) {
      this.file = file;
      this.keys = keys;
    }
  }

  /** Decrypted contents. */
  public static final class Opened {
    @NonNull public final byte[] payload;
    /** True if {@link #payload} is gzip-compressed (flag bit 0). */
    public final boolean gzip;

    Opened(@NonNull byte[] payload, boolean gzip) {
      this.payload = payload;
      this.gzip = gzip;
    }
  }

  /** @return true if {@code data} starts with the {@code DDBACKUP} magic. */
  public static boolean hasMagic(@NonNull byte[] data) {
    if (data.length < MAGIC.length) return false;
    for (int i = 0; i < MAGIC.length; i++) {
      if (data[i] != MAGIC[i]) return false;
    }
    return true;
  }

  /**
   * Encrypts a gzip-compressed payload with a new random salt and nonce and
   * {@link #DEFAULT_ITERATIONS}.
   */
  @NonNull
  public static Sealed seal(@NonNull byte[] gzipPayload, @NonNull char[] password) {
    return seal(gzipPayload, password, DEFAULT_ITERATIONS);
  }

  /** Same with a chosen iteration count (tests use low counts). */
  @NonNull
  static Sealed seal(@NonNull byte[] gzipPayload, @NonNull char[] password, int iterations) {
    byte[] salt = new byte[SALT_LENGTH];
    byte[] nonce = new byte[NONCE_LENGTH];
    RANDOM.nextBytes(salt);
    RANDOM.nextBytes(nonce);
    return seal(gzipPayload, password, iterations, salt, nonce, FLAG_GZIP);
  }

  /** Fully deterministic variant for golden-file tests. Never reuse a nonce in production. */
  @VisibleForTesting
  @NonNull
  static Sealed seal(@NonNull byte[] payload, @NonNull char[] password, int iterations,
                     @NonNull byte[] salt, @NonNull byte[] nonce, int flags) {
    if (iterations < 1 || iterations > MAX_ITERATIONS) {
      throw new IllegalArgumentException("iterations out of range");
    }
    if (salt.length != SALT_LENGTH || nonce.length != NONCE_LENGTH) {
      throw new IllegalArgumentException("bad salt/nonce length");
    }
    Keys keys = deriveKeys(password, salt, iterations);
    ByteBuffer header = ByteBuffer.allocate(HEADER_LENGTH); // big-endian by default
    header.put(MAGIC)
        .put((byte) FORMAT_VERSION)
        .put((byte) flags)
        .put((byte) KDF_PBKDF2_HMAC_SHA1)
        .put((byte) CIPHER_AES_256_GCM)
        .putInt(iterations)
        .put(salt)
        .put(nonce)
        .put(keys.check);
    byte[] headerBytes = header.array();
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keys.encKey, "AES"),
          new GCMParameterSpec(TAG_LENGTH * 8, nonce));
      cipher.updateAAD(headerBytes);
      byte[] file = new byte[HEADER_LENGTH + cipher.getOutputSize(payload.length)];
      System.arraycopy(headerBytes, 0, file, 0, HEADER_LENGTH);
      int written = cipher.doFinal(payload, 0, payload.length, file, HEADER_LENGTH);
      if (written != file.length - HEADER_LENGTH) file = Arrays.copyOf(file, HEADER_LENGTH + written);
      return new Sealed(file, keys);
    } catch (GeneralSecurityException e) {
      keys.wipe();
      throw new IllegalStateException("AES-GCM unavailable", e);
    }
  }

  /**
   * Decrypts a {@code .ddbackup} file.
   *
   * @throws BackupException {@code NOT_A_BACKUP} (no magic), {@code UNSUPPORTED_VERSION},
   *                         {@code WRONG_PASSWORD} or {@code DAMAGED}
   */
  @NonNull
  public static Opened open(@NonNull byte[] file, @NonNull char[] password) throws BackupException {
    Header header = Header.parse(file);
    Keys keys = deriveKeys(password, header.salt, header.iterations);
    try {
      return decrypt(file, header, keys);
    } finally {
      keys.wipe();
    }
  }

  /** Decrypts with already-derived keys (used to verify a freshly written export). */
  @NonNull
  public static Opened open(@NonNull byte[] file, @NonNull Keys keys) throws BackupException {
    return decrypt(file, Header.parse(file), keys);
  }

  private static Opened decrypt(byte[] file, Header header, Keys keys) throws BackupException {
    if (!CredentialHasher.constantTimeEquals(keys.check, header.check)) {
      throw new BackupException(BackupException.Reason.WRONG_PASSWORD, "Password check failed");
    }
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keys.encKey, "AES"),
          new GCMParameterSpec(TAG_LENGTH * 8, header.nonce));
      cipher.updateAAD(file, 0, HEADER_LENGTH);
      byte[] payload = cipher.doFinal(file, HEADER_LENGTH, file.length - HEADER_LENGTH);
      return new Opened(payload, (header.flags & FLAG_GZIP) != 0);
    } catch (AEADBadTagException e) {
      throw new BackupException(BackupException.Reason.DAMAGED, "Authentication failed", e);
    } catch (GeneralSecurityException e) {
      // e.g. a provider that reports a bad tag as BadPaddingException / IllegalBlockSizeException
      throw new BackupException(BackupException.Reason.DAMAGED, "Decryption failed", e);
    }
  }

  /** Parsed and validated fixed header. */
  static final class Header {
    final int flags;
    final int iterations;
    final byte[] salt;
    final byte[] nonce;
    final byte[] check;

    private Header(int flags, int iterations, byte[] salt, byte[] nonce, byte[] check) {
      this.flags = flags;
      this.iterations = iterations;
      this.salt = salt;
      this.nonce = nonce;
      this.check = check;
    }

    static Header parse(byte[] file) throws BackupException {
      if (!hasMagic(file)) {
        throw new BackupException(BackupException.Reason.NOT_A_BACKUP, "No DDBACKUP magic");
      }
      if (file.length <= OFF_VERSION) {
        throw new BackupException(BackupException.Reason.DAMAGED, "Truncated header");
      }
      // Check the version before the length: a future version may have a different header size.
      int version = file[OFF_VERSION] & 0xFF;
      if (version != FORMAT_VERSION) {
        throw new BackupException(BackupException.Reason.UNSUPPORTED_VERSION,
            "Unsupported format version " + version);
      }
      if (file.length < HEADER_LENGTH + TAG_LENGTH) {
        throw new BackupException(BackupException.Reason.DAMAGED, "Truncated file");
      }
      int flags = file[OFF_FLAGS] & 0xFF;
      int kdf = file[OFF_KDF] & 0xFF;
      int cipher = file[OFF_CIPHER] & 0xFF;
      if ((flags & ~KNOWN_FLAGS) != 0 || kdf != KDF_PBKDF2_HMAC_SHA1 || cipher != CIPHER_AES_256_GCM) {
        throw new BackupException(BackupException.Reason.UNSUPPORTED_VERSION,
            "Unsupported flags/KDF/cipher " + flags + "/" + kdf + "/" + cipher);
      }
      long iterations = ByteBuffer.wrap(file, OFF_ITERATIONS, 4).getInt() & 0xFFFFFFFFL;
      if (iterations < 1 || iterations > MAX_ITERATIONS) {
        throw new BackupException(BackupException.Reason.DAMAGED, "Bad iteration count " + iterations);
      }
      return new Header(flags, (int) iterations,
          Arrays.copyOfRange(file, OFF_SALT, OFF_SALT + SALT_LENGTH),
          Arrays.copyOfRange(file, OFF_NONCE, OFF_NONCE + NONCE_LENGTH),
          Arrays.copyOfRange(file, OFF_CHECK, OFF_CHECK + CHECK_LENGTH));
    }
  }

  /** PBKDF2 then HMAC-SHA256 key separation (see class docs). */
  @NonNull
  static Keys deriveKeys(@NonNull char[] password, @NonNull byte[] salt, int iterations) {
    char[] nfc = nfc(password);
    byte[] master = CredentialHasher.pbkdf2(nfc, salt, iterations, MASTER_KEY_LENGTH);
    Arrays.fill(nfc, '\0');
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(master, "HmacSHA256"));
      byte[] encKey = mac.doFinal(INFO_ENC);
      byte[] fullCheck = mac.doFinal(INFO_CHECK);
      byte[] check = Arrays.copyOf(fullCheck, CHECK_LENGTH);
      Arrays.fill(fullCheck, (byte) 0);
      return new Keys(encKey, check);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HmacSHA256 unavailable", e);
    } finally {
      Arrays.fill(master, (byte) 0);
    }
  }

  /** NFC-normalised copy of {@code password} (the intermediate String cannot be wiped). */
  private static char[] nfc(char[] password) {
    return Normalizer.normalize(CharBuffer.wrap(password), Normalizer.Form.NFC).toCharArray();
  }

  private static byte[] info(String label) {
    byte[] text = label.getBytes(StandardCharsets.US_ASCII);
    byte[] out = Arrays.copyOf(text, text.length + 1);
    out[text.length] = 0x01;
    return out;
  }
}
