package ai.tradepilot.user.auth;

import java.time.Instant;

/**
 * Tokens handed to a client after login or refresh.
 *
 * @param accessToken JWT to send as {@code Authorization: Bearer ...} on every API call
 * @param accessTokenExpiresAt when the access token expires; refresh shortly before
 * @param refreshToken opaque token to get a new pair; single use
 * @param refreshTokenExpiresAt when the refresh token expires
 */
public record AuthTokens(
    String accessToken,
    Instant accessTokenExpiresAt,
    String refreshToken,
    Instant refreshTokenExpiresAt) {}
