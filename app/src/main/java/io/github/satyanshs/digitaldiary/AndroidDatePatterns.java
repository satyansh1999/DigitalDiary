package io.github.satyanshs.digitaldiary;

import android.text.format.DateFormat;

import androidx.annotation.NonNull;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link DateLabels.PatternSource} backed by the platform's CLDR data
 * ({@link DateFormat#getBestDateTimePattern}, API 18+): the order, separators and month form
 * that the locale expects. Patterns are cached per locale and skeleton (list rows ask for the
 * same ones over and over). Falls back to another source if the platform call fails.
 */
final class AndroidDatePatterns implements DateLabels.PatternSource {
  private final DateLabels.PatternSource mFallback;
  private final ConcurrentHashMap<String, String> mCache = new ConcurrentHashMap<>();

  AndroidDatePatterns(@NonNull DateLabels.PatternSource fallback) {
    mFallback = fallback;
  }

  @NonNull
  @Override
  public String bestPattern(@NonNull String skeleton, @NonNull Locale locale) {
    String key = locale.toString() + '|' + skeleton;
    String pattern = mCache.get(key);
    if (pattern == null) {
      try {
        pattern = DateFormat.getBestDateTimePattern(locale, skeleton);
      } catch (RuntimeException e) {
        pattern = null;
      }
      if (pattern == null || pattern.isEmpty()) pattern = mFallback.bestPattern(skeleton, locale);
      mCache.put(key, pattern);
    }
    return pattern;
  }
}
