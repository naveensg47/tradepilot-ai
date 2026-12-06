package ai.tradepilot.user.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Security settings, bound from {@code tradepilot.security.*}. The JWT secret comes only from the
 * {@code TRADEPILOT_JWT_SECRET} environment variable (see docs/setup/credentials.md).
 *
 * @param jwt access token settings
 * @param refreshTokenTtl how long a refresh token (a login session) stays valid without use
 * @param signupEnabled whether {@code POST /api/v1/auth/signup} accepts new accounts; off by
 *     default so a deployed instance is not open to the world
 * @param login brute-force protection for the login endpoint
 */
@ConfigurationProperties("tradepilot.security")
public record SecurityProperties(
    @DefaultValue Jwt jwt,
    @DefaultValue("14d") Duration refreshTokenTtl,
    @DefaultValue("false") boolean signupEnabled,
    @DefaultValue Login login) {

  /**
   * Access token (JWT) settings.
   *
   * @param secret Base64 HMAC-SHA256 key of at least 32 bytes; blank means "not configured"
   * @param issuer value of the {@code iss} claim, checked on every request
   * @param accessTokenTtl lifetime of an access token; short because a JWT cannot be revoked
   * @param allowEphemeralSecret when no secret is configured, generate a random one at startup
   *     instead of failing. Only for local development: every restart logs everyone out
   */
  public record Jwt(
      @DefaultValue("") String secret,
      @DefaultValue("tradepilot") String issuer,
      @DefaultValue("15m") Duration accessTokenTtl,
      @DefaultValue("false") boolean allowEphemeralSecret) {}

  /**
   * Login throttling settings.
   *
   * @param maxFailures failed attempts allowed for one email before it is locked
   * @param lockout how long the lock lasts; also the window in which failures are counted
   */
  public record Login(@DefaultValue("5") int maxFailures, @DefaultValue("15m") Duration lockout) {}
}
