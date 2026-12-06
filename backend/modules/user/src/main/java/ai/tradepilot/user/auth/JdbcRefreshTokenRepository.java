package ai.tradepilot.user.auth;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link RefreshTokenRepository} on table {@code refresh_token}. Why
 * that table exists is documented on {@link RefreshToken} and in its database comment (Flyway V4).
 */
@Repository
public class JdbcRefreshTokenRepository implements RefreshTokenRepository {

  private static final String COLUMNS =
      "id, user_id, family_id, token_hash, created_at, expires_at, revoked_at";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcRefreshTokenRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public void insert(RefreshToken token) {
    jdbc.sql(
            "INSERT INTO refresh_token ("
                + COLUMNS
                + ") VALUES (:id, :user, :family, :hash, :created, :expires, :revoked)")
        .param("id", token.id())
        .param("user", token.userId())
        .param("family", token.familyId())
        .param("hash", token.tokenHash())
        .param("created", utc(token.createdAt()))
        .param("expires", utc(token.expiresAt()))
        .param("revoked", token.revokedAt() == null ? null : utc(token.revokedAt()))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<RefreshToken> findByHash(String tokenHash) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM refresh_token WHERE token_hash = :hash")
        .param("hash", tokenHash)
        .query(JdbcRefreshTokenRepository::mapRow)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public boolean revoke(UUID id, Instant at) {
    return jdbc.sql(
                "UPDATE refresh_token SET revoked_at = :at WHERE id = :id AND revoked_at IS NULL")
            .param("at", utc(at))
            .param("id", id)
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public int revokeFamily(UUID familyId, Instant at) {
    return jdbc.sql(
            "UPDATE refresh_token SET revoked_at = :at"
                + " WHERE family_id = :family AND revoked_at IS NULL")
        .param("at", utc(at))
        .param("family", familyId)
        .update();
  }

  /** Maps one result row to a token. */
  private static RefreshToken mapRow(ResultSet rs, int rowNum) throws SQLException {
    OffsetDateTime revoked = rs.getObject("revoked_at", OffsetDateTime.class);
    return new RefreshToken(
        rs.getObject("id", UUID.class),
        rs.getObject("user_id", UUID.class),
        rs.getObject("family_id", UUID.class),
        rs.getString("token_hash"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
        revoked == null ? null : revoked.toInstant());
  }

  /** Converts an instant to a UTC {@link OffsetDateTime} for TIMESTAMPTZ columns. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
