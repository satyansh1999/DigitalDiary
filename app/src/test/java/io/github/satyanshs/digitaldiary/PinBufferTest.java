package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** JVM tests for {@link PinBuffer}. */
public class PinBufferTest {

  @Test
  public void appendBackspaceTake() {
    PinBuffer b = new PinBuffer();
    for (char c : "5246".toCharArray()) b.append(c);
    b.backspace();
    b.append('3');
    assertEquals("5243", new String(b.toArray()));
    assertEquals("5243", new String(b.take()));
    assertTrue(b.isEmpty());
  }

  @Test
  public void overflow_neverMatchesTheFirstTwelveDigits() {
    PinBuffer b = new PinBuffer();
    for (int i = 0; i < PinRules.MAX_LENGTH + 3; i++) b.append('1');
    assertEquals(PinRules.MAX_LENGTH + 1, b.length());
    char[] out = b.take();
    assertEquals(PinRules.MAX_LENGTH + 1, out.length);
    assertEquals('x', out[PinRules.MAX_LENGTH]);
    assertEquals(0, b.length());
  }
}
