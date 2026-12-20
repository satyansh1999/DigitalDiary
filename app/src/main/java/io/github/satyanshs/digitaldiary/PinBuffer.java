package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * Digits typed so far on a PIN pad, kept in a {@code char[]} that is wiped on {@link #clear()}
 * (pure Java). Never stored in a Bundle or Intent; screens keep it in a ViewModel so it survives
 * rotation but not process death.
 *
 * <p>At most {@link PinRules#MAX_LENGTH} digits are stored. Typing more sets an "overflow" flag
 * instead of silently dropping digits, so that 13 digits whose first 12 are the PIN do not unlock
 * the diary: {@link #toArray()} then returns an array that cannot match any valid PIN.
 */
public final class PinBuffer {

  private final char[] mDigits = new char[PinRules.MAX_LENGTH];
  private int mLength;
  private boolean mOverflow;

  /** Appends a digit (or sets the overflow flag if the buffer is full). */
  public void append(char digit) {
    if (mLength < mDigits.length) {
      mDigits[mLength++] = digit;
    } else {
      mOverflow = true;
    }
  }

  /** Removes the last digit (and clears the overflow flag). */
  public void backspace() {
    if (mOverflow) {
      mOverflow = false;
    } else if (mLength > 0) {
      mDigits[--mLength] = '\0';
    }
  }

  /** @return number of digits typed, counting one extra if the buffer overflowed. */
  public int length() {
    return mLength + (mOverflow ? 1 : 0);
  }

  public boolean isEmpty() {
    return length() == 0;
  }

  /**
   * @return a copy of the digits (the caller wipes it). If the buffer overflowed, the copy has
   *         one extra {@code 'x'} so it can never equal a stored PIN.
   */
  @NonNull
  public char[] toArray() {
    char[] out = Arrays.copyOf(mDigits, mLength + (mOverflow ? 1 : 0));
    if (mOverflow) out[mLength] = 'x';
    return out;
  }

  /** {@link #toArray()} followed by {@link #clear()}. */
  @NonNull
  public char[] take() {
    char[] out = toArray();
    clear();
    return out;
  }

  /** Wipes and empties the buffer. */
  public void clear() {
    Arrays.fill(mDigits, '\0');
    mLength = 0;
    mOverflow = false;
  }
}
