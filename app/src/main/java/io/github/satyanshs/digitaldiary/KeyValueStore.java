package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Minimal persistent key/value storage used by {@link PinManager}. On Android it is backed by the
 * private SharedPreferences file {@code security_prefs} (see {@link SecurityEnv}); unit tests use
 * an in-memory map. Keeping this interface free of Android types is what lets {@link PinManager}
 * run on the JVM.
 *
 * <p>Writes go through an {@link Editor} and must be durable once {@link Editor#commit()} returns
 * true (SharedPreferences {@code commit()}, not {@code apply()}): the failed-attempt counter is
 * written before the slow hash runs, so killing the app mid-check still counts the attempt.
 */
public interface KeyValueStore {

  /** @return the stored string, or {@code null} if absent (or stored with another type). */
  @Nullable
  String getString(@NonNull String key);

  /** @return the stored long, or {@code defValue} if absent (or stored with another type). */
  long getLong(@NonNull String key, long defValue);

  /** @return a new batch of changes; nothing is written until {@link Editor#commit()}. */
  @NonNull
  Editor edit();

  /** A batch of changes applied atomically by {@link #commit()}. */
  interface Editor {
    @NonNull
    Editor putString(@NonNull String key, @NonNull String value);

    @NonNull
    Editor putLong(@NonNull String key, long value);

    @NonNull
    Editor remove(@NonNull String key);

    /** Writes synchronously. @return true if the change reached persistent storage. */
    boolean commit();
  }
}
