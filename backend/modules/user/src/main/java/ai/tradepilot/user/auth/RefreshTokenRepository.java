package ai.tradepilot.user.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Storage port for {@link RefreshToken} rows. */
public interface RefreshTokenRepository {

  /**
   * Stores a newly issued token.
   *
   * @param token the token row
   */
  void insert(RefreshToken token);

  /**
   * Finds a token by the hash of its value.
   *
   * @param tokenHash SHA-256 hex of the presented token
   * @return the row, or empty when no such token was ever issued
   */
  Optional<RefreshToken> findByHash(String tokenHash);

  /**
   * Revokes one token if it is still valid. Atomic, so two concurrent refreshes with the same token
   * cannot both succeed.
   *
   * @param id token id
   * @param at revocation time
   * @return true when this call revoked it, false when it was already revoked
   */
  boolean revoke(UUID id, Instant at);

  /**
   * Revokes every still-valid token of a login session.
   *
   * @param familyId session id
   * @param at revocation time
   * @return number of tokens revoked
   */
  int revokeFamily(UUID familyId, Instant at);
}
