package ai.tradepilot.user.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Random, unguessable token values and their hashes. Used for refresh tokens, which are opaque to
 * the client (unlike a JWT, they carry no data and are only meaningful to this server).
 */
final class OpaqueTokens {

  /** 256 bits of randomness: infeasible to guess. */
  private static final int TOKEN_BYTES = 32;

  private static final SecureRandom RANDOM = new SecureRandom();

  private OpaqueTokens() {}

  /** Generates a new URL-safe random token. */
  static String generate() {
    byte[] bytes = new byte[TOKEN_BYTES];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  /**
   * Hashes a token for storage. A fast hash (SHA-256) is fine here, unlike for passwords, because
   * the token is already 256 random bits, so there is nothing to brute force.
   *
   * @param token the token value
   * @return lower-case hex SHA-256
   */
  static String sha256(String token) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
    }
  }
}
