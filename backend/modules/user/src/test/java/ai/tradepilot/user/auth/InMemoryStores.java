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

  /** Authenticator secrets and recovery codes, with the same conditional-update rules as SQL. */
  static final class TwoFactor implements TwoFactorRepository {
    final Map<UUID, TwoFactorSecret> rows = new ConcurrentHashMap<>();
    final Map<UUID, Map<String, Instant>> codes = new ConcurrentHashMap<>();

    @Override
    public Optional<TwoFactorSecret> find(UUID userId) {
      return Optional.ofNullable(rows.get(userId));
    }

    @Override
    public boolean savePending(UUID userId, String secretCipher, Instant at) {
      TwoFactorSecret old = rows.get(userId);
      if (old != null && old.enabled()) {
        return false;
      }
      rows.put(userId, new TwoFactorSecret(userId, secretCipher, null, 0, at));
      return true;
    }

    @Override
    public boolean enable(UUID userId, long step, java.util.List<String> hashes, Instant at) {
      TwoFactorSecret old = rows.get(userId);
      if (old == null || old.enabled()) {
        return false;
      }
      rows.put(userId, new TwoFactorSecret(userId, old.secretCipher(), at, step, old.createdAt()));
      Map<String, Instant> fresh = new ConcurrentHashMap<>();
      hashes.forEach(h -> fresh.put(h, Instant.EPOCH));
      codes.put(userId, fresh);
      return true;
    }

    @Override
    public boolean markStepUsed(UUID userId, long step) {
      TwoFactorSecret old = rows.get(userId);
      if (old == null || old.lastUsedStep() >= step) {
        return false;
      }
      rows.put(
          userId,
          new TwoFactorSecret(userId, old.secretCipher(), old.enabledAt(), step, old.createdAt()));
      return true;
    }

    @Override
    public boolean useRecoveryCode(UUID userId, String codeHash, Instant at) {
      Map<String, Instant> mine = codes.getOrDefault(userId, Map.of());
      // Instant.EPOCH marks "unused" so ConcurrentHashMap needs no null values.
      return mine.replace(codeHash, Instant.EPOCH, at);
    }

    @Override
    public int recoveryCodesLeft(UUID userId) {
      return (int)
          codes.getOrDefault(userId, Map.of()).values().stream()
              .filter(Instant.EPOCH::equals)
              .count();
    }

    @Override
    public void delete(UUID userId) {
      rows.remove(userId);
      codes.remove(userId);
    }
  }
}
