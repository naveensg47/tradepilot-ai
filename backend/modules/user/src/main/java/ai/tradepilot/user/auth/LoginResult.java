package ai.tradepilot.user.auth;

import java.time.Instant;

/**
 * What a correct email and password lead to: tokens straight away, or (with two-step sign-in on) a
 * request for a code from the authenticator app first.
 */
public sealed interface LoginResult {

  /**
   * Signed in.
   *
   * @param tokens access and refresh tokens
   */
  record SignedIn(AuthTokens tokens) implements LoginResult {}

  /**
   * The password was right; send the challenge back with a code to finish signing in.
   *
   * @param challenge one-time value for {@code POST /api/v1/auth/login/code}
   * @param expiresAt when the challenge stops working
   */
  record CodeNeeded(String challenge, Instant expiresAt) implements LoginResult {}
}
