package io.github.satyanshs.digitaldiary;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts the password of the automatic backup for storing it, because backups are made without
 * the user. The key never leaves the Android Keystore; it needs no unlocking by the user, as the
 * backup also runs in the background.
 */
final class PasswordBox {

  /** Where the key is. An interface, because the Android Keystore exists only on a phone. */
  interface Keys {
    /** @return null if there is no key and {@code create} is false */
    @Nullable
    Key get(boolean create) throws GeneralSecurityException;

    void delete() throws GeneralSecurityException;
  }

  private static final String CIPHER = "AES/GCM/NoPadding";
  private static final int NONCE_LENGTH = 12;

  private final Keys mKeys;

  PasswordBox(@NonNull Keys keys) {
    mKeys = keys;
  }

  /** Does not change {@code password}. */
  @NonNull
  String seal(@NonNull char[] password) throws GeneralSecurityException {
    ByteBuffer encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password));
    byte[] plain = new byte[encoded.remaining()];
    encoded.get(plain);
    Arrays.fill(encoded.array(), (byte) 0);
    try {
      try {
        return seal(plain);
      } catch (GeneralSecurityException | RuntimeException e) {
        // The key may be damaged. Whatever it sealed is being replaced now anyway.
        destroy();
        return seal(plain);
      }
    } catch (RuntimeException e) {
      throw new GeneralSecurityException(e); // some phones throw these for a bad key
    } finally {
      Arrays.fill(plain, (byte) 0);
    }
  }

  @NonNull
  private String seal(@NonNull byte[] plain) throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance(CIPHER);
    cipher.init(Cipher.ENCRYPT_MODE, mKeys.get(true));
    byte[] secret = cipher.doFinal(plain);
    byte[] nonce = cipher.getIV(); // chosen by the Keystore, which allows no other
    byte[] all = Arrays.copyOf(nonce, nonce.length + secret.length);
    System.arraycopy(secret, 0, all, nonce.length, secret.length);
    return CredentialHasher.toHex(all);
  }

  /** @throws GeneralSecurityException if the key is gone or the text was changed */
  @NonNull
  char[] open(@Nullable String sealed) throws GeneralSecurityException {
    if (sealed == null) throw new GeneralSecurityException("No password");
    try {
      Key key = mKeys.get(false);
      if (key == null) throw new GeneralSecurityException("The key is gone");
      byte[] all = CredentialHasher.fromHex(sealed);
      Cipher cipher = Cipher.getInstance(CIPHER);
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, NONCE_LENGTH));
      byte[] plain = cipher.doFinal(all, NONCE_LENGTH, all.length - NONCE_LENGTH);
      CharBuffer decoded = StandardCharsets.UTF_8.decode(ByteBuffer.wrap(plain));
      Arrays.fill(plain, (byte) 0);
      char[] password = new char[decoded.remaining()];
      decoded.get(password);
      Arrays.fill(decoded.array(), '\0');
      return password;
    } catch (RuntimeException e) {
      throw new GeneralSecurityException(e);
    }
  }

  /** Makes everything that was sealed unreadable. */
  void destroy() {
    try {
      mKeys.delete();
    } catch (GeneralSecurityException | RuntimeException e) {
      // The sealed text is deleted as well, so the key alone is of no use.
    }
  }

  /** The key in the Android Keystore, which has AES keys since Android 6. */
  @RequiresApi(Build.VERSION_CODES.M)
  static final class Keystore implements Keys {
    private static final String PROVIDER = "AndroidKeyStore";
    private static final String ALIAS = "auto_backup_password";

    @Nullable
    @Override
    public Key get(boolean create) throws GeneralSecurityException {
      Key key = keyStore().getKey(ALIAS, null);
      if (key != null || !create) return key;
      KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
      generator.init(new KeyGenParameterSpec.Builder(ALIAS,
          KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
          .build());
      return generator.generateKey();
    }

    @Override
    public void delete() throws GeneralSecurityException {
      keyStore().deleteEntry(ALIAS);
    }

    @NonNull
    private static KeyStore keyStore() throws GeneralSecurityException {
      KeyStore store = KeyStore.getInstance(PROVIDER);
      try {
        store.load(null);
      } catch (IOException e) {
        throw new GeneralSecurityException(e);
      }
      return store;
    }
  }
}
