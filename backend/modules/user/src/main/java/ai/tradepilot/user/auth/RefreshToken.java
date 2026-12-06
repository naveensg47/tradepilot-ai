package ai.tradepilot.user.auth;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One refresh token, as stored. The token value itself is never stored, only its SHA-256 hash.
 *
 * <p><b>Table {@code refresh_token}</b> (Flyway V4, mapped by {@link JdbcRefreshTokenRepository}).
 * Why it exists: JWT access tokens are short-lived and cannot be revoked, so a longer session needs
 * a second credential that the server can revoke (logout, stolen token, disabled user). Each use
 * rotates the token, and all tokens of one login share a {@code familyId} so reuse of an old token
 * can revoke the whole session.
 *
 * @param id row id
 * @param userId owner of the session
 * @param familyId shared by every token rotated from the same login
 * @param tokenHash SHA-256 (hex) of the token value
 * @param createdAt when it was issued
 * @param expiresAt when it stops being accepted
 * @param revokedAt when it was used, logged out or revoked; null while still valid
 */
public record RefreshToken(
    UUID id,
    UUID userId,
    UUID familyId,
    String tokenHash,
    Instant createdAt,
    Instant expiresAt,
    Instant revokedAt) {

  /** Validates required fields. */
  public RefreshToken {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(familyId, "familyId");
    Objects.requireNonNull(tokenHash, "tokenHash");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(expiresAt, "expiresAt");
  }

  /** Returns true once the token has been used, logged out or revoked. */
  public boolean isRevoked() {
    return revokedAt != null;
  }

  /**
   * Returns true when the token is past its expiry.
   *
   * @param now current time
   */
  public boolean isExpired(Instant now) {
    return !now.isBefore(expiresAt);
  }
}
