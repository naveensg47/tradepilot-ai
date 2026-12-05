package ai.tradepilot.user.auth;

import ai.tradepilot.user.AppUser;
import ai.tradepilot.user.UserRepository;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.dao.DuplicateKeyException;

/**
 * In-memory fakes of the repositories, so service tests exercise real behaviour (rotation,
 * revocation) without a database. The SQL itself is covered by AuthFlowIT in the app module.
 */
final class InMemoryStores {

  private InMemoryStores() {}

  /** Users keyed by id, with the same unique-email rule as the table. */
  static final class Users implements UserRepository {
    final Map<UUID, AppUser> byId = new ConcurrentHashMap<>();

    @Override
    public void insert(AppUser user) {
      if (byId.values().stream().anyMatch(u -> u.email().equals(user.email()))) {
        throw new DuplicateKeyException("app_user_email_uq");
      }
      byId.put(user.id(), user);
    }

    @Override
    public Optional<AppUser> findByEmail(String email) {
      return byId.values().stream().filter(u -> u.email().equals(email)).findFirst();
    }

    @Override
    public Optional<AppUser> findById(UUID id) {
      return Optional.ofNullable(byId.get(id));
    }
  }

  /** Refresh tokens keyed by id. */
  static final class Tokens implements RefreshTokenRepository {
    final Map<UUID, RefreshToken> byId = new ConcurrentHashMap<>();

    @Override
    public void insert(RefreshToken token) {
      byId.put(token.id(), token);
    }

    @Override
    public Optional<RefreshToken> findByHash(String tokenHash) {
      return byId.values().stream().filter(t -> t.tokenHash().equals(tokenHash)).findFirst();
    }

    @Override
    public boolean revoke(UUID id, Instant at) {
      RefreshToken t = byId.get(id);
      if (t == null || t.isRevoked()) {
        return false;
      }
      byId.put(id, revoked(t, at));
      return true;
    }

    @Override
    public int revokeFamily(UUID familyId, Instant at) {
      int count = 0;
      for (RefreshToken t : byId.values()) {
        if (t.familyId().equals(familyId) && !t.isRevoked()) {
          byId.put(t.id(), revoked(t, at));
          count++;
        }
      }
      return count;
    }

    private static RefreshToken revoked(RefreshToken t, Instant at) {
      return new RefreshToken(
          t.id(), t.userId(), t.familyId(), t.tokenHash(), t.createdAt(), t.expiresAt(), at);
    }
  }
}
