package ai.tradepilot.user.auth;

import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns the configured JWT secret into an HMAC-SHA256 key, failing fast when it is missing or too
 * weak. A server that silently ran with a guessable key would let anyone forge tokens.
 */
public final class JwtKeys {

  private static final Logger log = LoggerFactory.getLogger(JwtKeys.class);

  /** HS256 needs a key at least as long as the hash output (RFC 7518 section 3.2). */
  static final int MIN_KEY_BYTES = 32;

  private static final String ALGORITHM = "HmacSHA256";

  private JwtKeys() {}

  /**
   * Resolves the signing key.
   *
   * @param jwt JWT settings
   * @return the HMAC key used to sign and verify access tokens
   * @throws IllegalStateException when no usable secret is configured and ephemeral keys are off
   */
  public static SecretKey resolve(SecurityProperties.Jwt jwt) {
    if (jwt.secret().isBlank()) {
      if (!jwt.allowEphemeralSecret()) {
        throw new IllegalStateException(
            "TRADEPILOT_JWT_SECRET is not set. Generate one with 'openssl rand -base64 48' and put"
                + " it in .env (see docs/setup/credentials.md), or run with the 'local' profile.");
      }
      byte[] random = new byte[MIN_KEY_BYTES];
      new SecureRandom().nextBytes(random);
      log.warn(
          "No JWT secret configured: using a random key for this run. Tokens stop working on"
              + " restart. Set TRADEPILOT_JWT_SECRET for anything but local development.");
      return new SecretKeySpec(random, ALGORITHM);
    }
    byte[] bytes;
    try {
      bytes = Base64.getDecoder().decode(jwt.secret().strip());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("TRADEPILOT_JWT_SECRET must be Base64 encoded", e);
    }
    if (bytes.length < MIN_KEY_BYTES) {
      throw new IllegalStateException(
          "TRADEPILOT_JWT_SECRET must decode to at least %d bytes, got %d"
              .formatted(MIN_KEY_BYTES, bytes.length));
    }
    log.info("JWT signing key loaded ({} bytes)", bytes.length);
    return new SecretKeySpec(bytes, ALGORITHM);
  }
}
