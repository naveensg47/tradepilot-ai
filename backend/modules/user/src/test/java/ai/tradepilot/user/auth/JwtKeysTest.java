package ai.tradepilot.user.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** The signing key must never silently fall back to something weak. */
class JwtKeysTest {

  @Test
  void missingSecretFailsStartupUnlessEphemeralAllowed() {
    assertThatThrownBy(() -> JwtKeys.resolve(jwt("", false)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("TRADEPILOT_JWT_SECRET is not set");

    assertThat(JwtKeys.resolve(jwt("", true)).getEncoded()).hasSize(JwtKeys.MIN_KEY_BYTES);
  }

  @Test
  void rejectsShortOrMalformedSecrets() {
    String short16 = Base64.getEncoder().encodeToString(new byte[16]);
    assertThatThrownBy(() -> JwtKeys.resolve(jwt(short16, false)))
        .hasMessageContaining("at least 32 bytes");
    assertThatThrownBy(() -> JwtKeys.resolve(jwt("not base64 !!", false)))
        .hasMessageContaining("Base64");
  }

  @Test
  void acceptsA48ByteSecret() {
    String secret = Base64.getEncoder().encodeToString(new byte[48]);
    assertThat(JwtKeys.resolve(jwt(secret, false)).getAlgorithm()).isEqualTo("HmacSHA256");
  }

  private static SecurityProperties.Jwt jwt(String secret, boolean ephemeral) {
    return new SecurityProperties.Jwt(secret, "tradepilot", Duration.ofMinutes(15), ephemeral);
  }
}
