package ai.tradepilot.user.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** Encryption of authenticator secrets at rest. */
class SecretCipherTest {

  @Test
  void roundTripsWithAFreshIvEachTime() {
    SecretCipher cipher = new SecretCipher(TwoFactorFixture.SETTINGS);
    byte[] secret = {1, 2, 3, 4, 5};

    String first = cipher.encrypt(secret);
    String second = cipher.encrypt(secret);

    assertThat(first).startsWith("v1:").isNotEqualTo(second);
    assertThat(cipher.decrypt(first)).isEqualTo(secret);
  }

  @Test
  void aDifferentKeyOrAlteredRowFailsLoudly() {
    String stored = new SecretCipher(TwoFactorFixture.SETTINGS).encrypt(new byte[] {7});
    byte[] otherKey = new byte[32];
    otherKey[0] = 1;
    SecretCipher other = new SecretCipher(settings(Base64.getEncoder().encodeToString(otherKey)));

    assertThatThrownBy(() -> other.decrypt(stored)).isInstanceOf(IllegalStateException.class);
    String altered = stored.substring(0, stored.length() - 2) + "AA";
    assertThatThrownBy(() -> new SecretCipher(TwoFactorFixture.SETTINGS).decrypt(altered))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void blankKeyMeansUnavailableAndBadKeyStopsStartUp() {
    assertThat(new SecretCipher(settings("")).available()).isFalse();
    assertThatThrownBy(() -> new SecretCipher(settings("not base64!")))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(
            () -> new SecretCipher(settings(Base64.getEncoder().encodeToString(new byte[16]))))
        .hasMessageContaining("32 bytes");
  }

  private static TwoFactorProperties settings(String key) {
    return new TwoFactorProperties(key, "TradePilot", Duration.ofMinutes(5), 3, 4);
  }
}
