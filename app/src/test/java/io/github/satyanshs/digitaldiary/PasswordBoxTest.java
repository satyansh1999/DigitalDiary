package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.SecureRandom;

import javax.crypto.spec.SecretKeySpec;

/** JVM tests for {@link PasswordBox} with a key in memory instead of the Android Keystore. */
public class PasswordBoxTest {

  private static final class FakeKeys implements PasswordBox.Keys {
    Key key;

    @Override
    public Key get(boolean create) {
      if (key == null && create) {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        key = new SecretKeySpec(bytes, "AES");
      }
      return key;
    }

    @Override
    public void delete() {
      key = null;
    }
  }

  private static final char[] PASSWORD = "Pässwort पासवर्ड 😀".toCharArray();

  private final FakeKeys mKeys = new FakeKeys();
  private final PasswordBox mBox = new PasswordBox(mKeys);

  private void assertCannotOpen(String sealed) {
    try {
      mBox.open(sealed);
      fail("no exception");
    } catch (GeneralSecurityException expected) {
      // as it should be
    }
  }

  @Test
  public void opensWhatItSealed_andLeavesThePasswordAlone() throws Exception {
    char[] password = PASSWORD.clone();
    String sealed = mBox.seal(password);
    assertArrayEquals(PASSWORD, password);
    assertArrayEquals(PASSWORD, mBox.open(sealed));
    assertArrayEquals(PASSWORD, new PasswordBox(mKeys).open(sealed));
  }

  @Test
  public void sealedText_isNotThePassword_andDiffersEachTime() throws Exception {
    char[] password = "simple password".toCharArray();
    String sealed = mBox.seal(password);
    assertFalse(sealed.contains("simple"));
    assertFalse(sealed.contains(CredentialHasher.toHex("simple".getBytes("UTF-8"))));
    assertNotEquals(sealed, mBox.seal(password));
  }

  @Test
  public void lostKey_missingOrChangedText_cannotBeOpened() throws Exception {
    String sealed = mBox.seal(PASSWORD);
    char last = sealed.charAt(sealed.length() - 1);
    assertCannotOpen(null);
    assertCannotOpen("");
    assertCannotOpen("not hex");
    assertCannotOpen(sealed.substring(0, 10));
    assertCannotOpen(sealed.substring(0, sealed.length() - 1) + (last == '0' ? '1' : '0'));
    mBox.destroy();
    assertCannotOpen(sealed);
  }

  @Test
  public void damagedKey_isReplacedWhenSealing() throws Exception {
    mKeys.key = new SecretKeySpec(new byte[5], "AES"); // not a length that AES has
    assertArrayEquals(PASSWORD, mBox.open(mBox.seal(PASSWORD)));
  }
}
