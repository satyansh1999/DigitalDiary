package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Android implementations of the small interfaces the pure-Java security classes depend on:
 * {@link KeyValueStore} over private SharedPreferences, and {@link Clock} over
 * {@link SystemClock#elapsedRealtime()}.
 *
 * <p>Plain (not Encrypted) SharedPreferences on purpose: the file only holds salted PBKDF2
 * hashes, the plain-text question and lockout counters, and the app's sandbox already protects
 * it as well as it protects the (unencrypted) diary database. EncryptedSharedPreferences is
 * deprecated and would add a Keystore dependency without protecting anything the database does
 * not already expose. See docs/SECURITY.md.
 */
final class SecurityEnv {

  private SecurityEnv() {}

  /** The real clocks. */
  static final Clock SYSTEM_CLOCK = new Clock() {
    @Override
    public long elapsedRealtime() {
      return SystemClock.elapsedRealtime();
    }

    @Override
    public long currentTimeMillis() {
      return System.currentTimeMillis();
    }
  };

  /** @return a store over the private SharedPreferences file {@code name}; writes use commit(). */
  @NonNull
  static KeyValueStore prefsStore(@NonNull Context context, @NonNull String name) {
    return new PrefsStore(context.getSharedPreferences(name, Context.MODE_PRIVATE));
  }

  private static final class PrefsStore implements KeyValueStore {
    private final SharedPreferences mPrefs;

    PrefsStore(SharedPreferences prefs) {
      mPrefs = prefs;
    }

    @Nullable
    @Override
    public String getString(@NonNull String key) {
      try {
        return mPrefs.getString(key, null);
      } catch (ClassCastException e) {
        return null;
      }
    }

    @Override
    public long getLong(@NonNull String key, long defValue) {
      try {
        return mPrefs.getLong(key, defValue);
      } catch (ClassCastException e) {
        return defValue;
      }
    }

    @NonNull
    @Override
    public Editor edit() {
      final SharedPreferences.Editor editor = mPrefs.edit();
      return new Editor() {
        @NonNull
        @Override
        public Editor putString(@NonNull String key, @NonNull String value) {
          editor.putString(key, value);
          return this;
        }

        @NonNull
        @Override
        public Editor putLong(@NonNull String key, long value) {
          editor.putLong(key, value);
          return this;
        }

        @NonNull
        @Override
        public Editor remove(@NonNull String key) {
          editor.remove(key);
          return this;
        }

        @Override
        public boolean commit() {
          // Synchronous on purpose: the lockout counter must be on disk before the hash runs.
          return editor.commit();
        }
      };
    }
  }
}
