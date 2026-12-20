package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

/**
 * What counts as an acceptable PIN (pure Java, unit-tested by {@code PinRulesTest}).
 *
 * <p>The lock screen has six hidden tap zones, so a PIN can only contain the digits '1'-'6'.
 * Rules for a <b>new</b> PIN (existing PINs are never re-checked):
 * <ul>
 *   <li>{@link #MIN_LENGTH}-{@link #MAX_LENGTH} digits;</li>
 *   <li>not all the same digit (11111);</li>
 *   <li>not a strictly ascending or descending run (12345, 23456, 654321...).</li>
 * </ul>
 * With 6 symbols, 5 digits give 7,776 combinations and 8 digits about 1.7 million; the lockout in
 * {@link LockoutPolicy} is what makes guessing slow, not the PIN length alone.
 */
public final class PinRules {

  public static final int MIN_LENGTH = 5;
  public static final int MAX_LENGTH = 12;
  public static final char MIN_DIGIT = '1';
  public static final char MAX_DIGIT = '6';

  /** Why a PIN was rejected, or {@link #OK}. */
  public enum Problem { OK, TOO_SHORT, TOO_LONG, INVALID_DIGIT, ALL_SAME, SEQUENCE }

  private PinRules() {}

  /** Checks a proposed new PIN. Does not modify {@code pin}. */
  @NonNull
  public static Problem check(@NonNull char[] pin) {
    for (char c : pin) {
      if (c < MIN_DIGIT || c > MAX_DIGIT) return Problem.INVALID_DIGIT;
    }
    if (pin.length < MIN_LENGTH) return Problem.TOO_SHORT;
    if (pin.length > MAX_LENGTH) return Problem.TOO_LONG;

    boolean allSame = true;
    boolean ascending = true;
    boolean descending = true;
    for (int i = 1; i < pin.length; i++) {
      int step = pin[i] - pin[i - 1];
      if (step != 0) allSame = false;
      if (step != 1) ascending = false;
      if (step != -1) descending = false;
    }
    if (allSame) return Problem.ALL_SAME;
    if (ascending || descending) return Problem.SEQUENCE;
    return Problem.OK;
  }

  /** @return true if {@code c} can be entered on the pad. */
  public static boolean isPadDigit(char c) {
    return c >= MIN_DIGIT && c <= MAX_DIGIT;
  }
}
