package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** {@link KeyValueStore} backed by a map, for JVM tests. Can simulate failed commits. */
final class InMemoryKeyValueStore implements KeyValueStore {

  final Map<String, Object> values = new HashMap<>();
  boolean failCommits;
  int commits;

  @Nullable
  @Override
  public String getString(@NonNull String key) {
    Object v = values.get(key);
    return v instanceof String ? (String) v : null;
  }

  @Override
  public long getLong(@NonNull String key, long defValue) {
    Object v = values.get(key);
    return v instanceof Long ? (Long) v : defValue;
  }

  @NonNull
  @Override
  public Editor edit() {
    final Map<String, Object> puts = new HashMap<>();
    final Set<String> removes = new HashSet<>();
    return new Editor() {
      @NonNull
      @Override
      public Editor putString(@NonNull String key, @NonNull String value) {
        puts.put(key, value);
        removes.remove(key);
        return this;
      }

      @NonNull
      @Override
      public Editor putLong(@NonNull String key, long value) {
        puts.put(key, value);
        removes.remove(key);
        return this;
      }

      @NonNull
      @Override
      public Editor remove(@NonNull String key) {
        removes.add(key);
        puts.remove(key);
        return this;
      }

      @Override
      public boolean commit() {
        if (failCommits) return false;
        commits++;
        for (String k : removes) values.remove(k);
        values.putAll(puts);
        return true;
      }
    };
  }
}
