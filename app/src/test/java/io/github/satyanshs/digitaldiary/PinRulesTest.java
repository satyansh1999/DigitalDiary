package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** JVM tests for {@link PinRules}. */
public class PinRulesTest {

  private static PinRules.Problem check(String pin) {
    return PinRules.check(pin.toCharArray());
  }

  @Test
  public void acceptsReasonablePins() {
    assertEquals(PinRules.Problem.OK, check("52463"));
    assertEquals(PinRules.Problem.OK, check("13524"));
    assertEquals(PinRules.Problem.OK, check("112233"));
    assertEquals(PinRules.Problem.OK, check("123465"));
    assertEquals(PinRules.Problem.OK, check("615243615243"));
    assertEquals(PinRules.Problem.OK, check("11112")); // not all the same
  }

  @Test
  public void length() {
    assertEquals(PinRules.Problem.TOO_SHORT, check(""));
    assertEquals(PinRules.Problem.TOO_SHORT, check("5246"));
    assertEquals(PinRules.Problem.OK, check("524631524631"));
    assertEquals(PinRules.Problem.TOO_LONG, check("5246315246315"));
  }

  @Test
  public void onlyDigitsOneToSix() {
    assertEquals(PinRules.Problem.INVALID_DIGIT, check("52460"));
    assertEquals(PinRules.Problem.INVALID_DIGIT, check("52467"));
    assertEquals(PinRules.Problem.INVALID_DIGIT, check("5246a"));
    assertEquals(PinRules.Problem.INVALID_DIGIT, check("5246x")); // PinBuffer overflow marker
    assertEquals(PinRules.Problem.INVALID_DIGIT, check("٥٢٤٦٣")); // Arabic-Indic digits
  }

  @Test
  public void rejectsAllSame() {
    assertEquals(PinRules.Problem.ALL_SAME, check("11111"));
    assertEquals(PinRules.Problem.ALL_SAME, check("666666666666"));
  }

  @Test
  public void rejectsRuns() {
    assertEquals(PinRules.Problem.SEQUENCE, check("12345"));
    assertEquals(PinRules.Problem.SEQUENCE, check("23456"));
    assertEquals(PinRules.Problem.SEQUENCE, check("123456"));
    assertEquals(PinRules.Problem.SEQUENCE, check("54321"));
    assertEquals(PinRules.Problem.SEQUENCE, check("65432"));
    assertEquals(PinRules.Problem.SEQUENCE, check("654321"));
  }
}
