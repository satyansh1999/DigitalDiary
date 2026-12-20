package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Turns diary entries into backup file bytes and back (pure Java, unit-tested by
 * {@code BackupFilesTest}). No file or Android I/O happens here; {@link BackupController} does
 * that through the Storage Access Framework.
 *
 * <ul>
 *   <li><b>Encrypted</b> ({@code .ddbackup}, written by this version): the v2 CSV text from
 *       {@link DiaryBackup#write}, encoded as UTF-8, gzip-compressed, then encrypted by
 *       {@link BackupCrypto}.</li>
 *   <li><b>Plain</b> (read only, for migrating from older installs): the v2.0 CSV with header,
 *       with or without a UTF-8 BOM, or the v1 {@code ==>>} format; parsed by
 *       {@link DiaryBackup#read} after a strict UTF-8 check.</li>
 * </ul>
 * Sizes are capped ({@link #MAX_FILE_BYTES}, {@link #MAX_PAYLOAD_BYTES}) so a huge or malicious
 * file (e.g. a "gzip bomb") cannot exhaust memory.
 */
public final class BackupFiles {

  /** Largest backup file that will be read. */
  public static final int MAX_FILE_BYTES = 64 * 1024 * 1024;
  /** Largest decompressed payload that will be accepted. */
  public static final int MAX_PAYLOAD_BYTES = 256 * 1024 * 1024;

  private BackupFiles() {}

  /**
   * Reads a whole stream, failing once it exceeds {@code maxBytes}. Does not close {@code in}.
   *
   * @throws BackupException {@code TOO_LARGE}
   */
  @NonNull
  public static byte[] readAll(@NonNull InputStream in, int maxBytes) throws IOException, BackupException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[64 * 1024];
    long total = 0;
    int n;
    while ((n = in.read(buf)) != -1) {
      total += n;
      if (total > maxBytes) {
        throw new BackupException(BackupException.Reason.TOO_LARGE, "File larger than " + maxBytes);
      }
      out.write(buf, 0, n);
    }
    return out.toByteArray();
  }

  /** @return true if {@code data} is an encrypted {@code .ddbackup} (starts with the magic). */
  public static boolean isEncrypted(@NonNull byte[] data) {
    return BackupCrypto.hasMagic(data);
  }

  /** Builds an encrypted backup of {@code entries} ({@link BackupCrypto#DEFAULT_ITERATIONS}). */
  @NonNull
  public static BackupCrypto.Sealed createEncrypted(@NonNull List<DiaryEntry> entries,
                                                    @NonNull char[] password) throws IOException {
    return createEncrypted(entries, password, BackupCrypto.DEFAULT_ITERATIONS);
  }

  @VisibleForTesting
  @NonNull
  static BackupCrypto.Sealed createEncrypted(@NonNull List<DiaryEntry> entries,
                                             @NonNull char[] password, int iterations) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (Writer writer = new OutputStreamWriter(new GZIPOutputStream(bytes), StandardCharsets.UTF_8)) {
      DiaryBackup.write(entries, writer);
    } // closing finishes the gzip stream
    return BackupCrypto.seal(bytes.toByteArray(), password, iterations);
  }

  /**
   * Decrypts and parses an encrypted backup.
   *
   * @throws BackupException {@code WRONG_PASSWORD}, {@code DAMAGED}, {@code UNSUPPORTED_VERSION},
   *                         {@code TOO_LARGE} or {@code NOT_A_BACKUP}
   */
  @NonNull
  public static List<DiaryEntry> readEncrypted(@NonNull byte[] file, @NonNull char[] password)
      throws BackupException {
    return parseOpened(BackupCrypto.open(file, password), MAX_PAYLOAD_BYTES);
  }

  /** Decrypts and parses with known keys (verifying a just-written export). */
  @NonNull
  public static List<DiaryEntry> readEncrypted(@NonNull byte[] file, @NonNull BackupCrypto.Keys keys)
      throws BackupException {
    return parseOpened(BackupCrypto.open(file, keys), MAX_PAYLOAD_BYTES);
  }

  @VisibleForTesting
  @NonNull
  static List<DiaryEntry> parseOpened(@NonNull BackupCrypto.Opened opened, int maxPayloadBytes)
      throws BackupException {
    byte[] payload = opened.gzip ? gunzip(opened.payload, maxPayloadBytes) : opened.payload;
    try {
      return DiaryBackup.read(new StringReader(decodeUtf8Strict(payload)));
    } catch (CharacterCodingException | DiaryBackup.BackupFormatException e) {
      // The content was authenticated, so this is not tampering; still, it can't be imported.
      throw new BackupException(BackupException.Reason.DAMAGED, "Decrypted content is not a backup", e);
    } catch (IOException e) {
      throw new BackupException(BackupException.Reason.DAMAGED, "Could not read decrypted content", e);
    }
  }

  /**
   * Parses an older, unencrypted backup (v2.0 CSV or v1 {@code ==>>}).
   *
   * @throws BackupException {@code NOT_A_BACKUP} if the bytes are empty, not valid UTF-8, or not
   *                         a backup in either format
   */
  @NonNull
  public static List<DiaryEntry> readPlain(@NonNull byte[] data) throws BackupException {
    if (data.length == 0) {
      throw new BackupException(BackupException.Reason.NOT_A_BACKUP, "Empty file");
    }
    try {
      return DiaryBackup.read(new StringReader(decodeUtf8Strict(data)));
    } catch (CharacterCodingException e) {
      throw new BackupException(BackupException.Reason.NOT_A_BACKUP, "Not UTF-8 text", e);
    } catch (DiaryBackup.BackupFormatException e) {
      throw new BackupException(BackupException.Reason.NOT_A_BACKUP, "Not a backup: " + e.getMessage(), e);
    } catch (IOException e) {
      throw new BackupException(BackupException.Reason.NOT_A_BACKUP, "Unreadable", e);
    }
  }

  /** UTF-8 decoding that fails on malformed input instead of inserting U+FFFD. */
  @NonNull
  static String decodeUtf8Strict(@NonNull byte[] data) throws CharacterCodingException {
    return StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(data))
        .toString();
  }

  /**
   * Decompresses gzip, failing once the output exceeds {@code maxBytes}.
   *
   * @throws BackupException {@code TOO_LARGE}, or {@code DAMAGED} if it is not valid gzip
   */
  @NonNull
  static byte[] gunzip(@NonNull byte[] data, int maxBytes) throws BackupException {
    try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) {
      return readAll(in, maxBytes);
    } catch (IOException e) {
      throw new BackupException(BackupException.Reason.DAMAGED, "Bad gzip data", e);
    }
  }
}
