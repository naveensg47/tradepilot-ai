package ai.tradepilot.user.auth;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link TwoFactorRepository} on tables {@code user_two_factor} and
 * {@code user_recovery_code} (Flyway V31). Why the tables exist is on {@link TwoFactorSecret} and
 * in their database comments.
 */
@Repository
public class JdbcTwoFactorRepository implements TwoFactorRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTwoFactorRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<TwoFactorSecret> find(UUID userId) {
    return jdbc.sql(
            "SELECT user_id, secret_cipher, enabled_at, last_used_step, created_at"
                + " FROM user_two_factor WHERE user_id = :user")
        .param("user", userId)
        .query(JdbcTwoFactorRepository::mapRow)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public boolean savePending(UUID userId, String secretCipher, Instant at) {
    return jdbc.sql(
                "INSERT INTO user_two_factor (user_id, secret_cipher, last_used_step, created_at)"
                    + " VALUES (:user, :secret, 0, :at)"
                    + " ON CONFLICT (user_id) DO UPDATE"
                    + " SET secret_cipher = EXCLUDED.secret_cipher, last_used_step = 0,"
                    + " created_at = EXCLUDED.created_at"
                    + " WHERE user_two_factor.enabled_at IS NULL")
            .param("user", userId)
            .param("secret", secretCipher)
            .param("at", utc(at))
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public boolean enable(UUID userId, long step, List<String> recoveryCodeHashes, Instant at) {
    int updated =
        jdbc.sql(
                "UPDATE user_two_factor SET enabled_at = :at, last_used_step = :step"
                    + " WHERE user_id = :user AND enabled_at IS NULL")
            .param("at", utc(at))
            .param("step", step)
            .param("user", userId)
            .update();
    if (updated != 1) {
      return false;
    }
    jdbc.sql("DELETE FROM user_recovery_code WHERE user_id = :user").param("user", userId).update();
    for (String hash : recoveryCodeHashes) {
      jdbc.sql("INSERT INTO user_recovery_code (user_id, code_hash) VALUES (:user, :hash)")
          .param("user", userId)
          .param("hash", hash)
          .update();
    }
    return true;
  }

  /** {@inheritDoc} */
  @Override
  public boolean markStepUsed(UUID userId, long step) {
    return jdbc.sql(
                "UPDATE user_two_factor SET last_used_step = :step"
                    + " WHERE user_id = :user AND last_used_step < :step")
            .param("step", step)
            .param("user", userId)
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public boolean useRecoveryCode(UUID userId, String codeHash, Instant at) {
    return jdbc.sql(
                "UPDATE user_recovery_code SET used_at = :at"
                    + " WHERE user_id = :user AND code_hash = :hash AND used_at IS NULL")
            .param("at", utc(at))
            .param("user", userId)
            .param("hash", codeHash)
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public int recoveryCodesLeft(UUID userId) {
    return jdbc.sql(
            "SELECT count(*) FROM user_recovery_code WHERE user_id = :user AND used_at IS NULL")
        .param("user", userId)
        .query(Integer.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public void delete(UUID userId) {
    jdbc.sql("DELETE FROM user_recovery_code WHERE user_id = :user").param("user", userId).update();
    jdbc.sql("DELETE FROM user_two_factor WHERE user_id = :user").param("user", userId).update();
  }

  /** Maps one result row. */
  private static TwoFactorSecret mapRow(ResultSet rs, int rowNum) throws SQLException {
    OffsetDateTime enabled = rs.getObject("enabled_at", OffsetDateTime.class);
    return new TwoFactorSecret(
        rs.getObject("user_id", UUID.class),
        rs.getString("secret_cipher"),
        enabled == null ? null : enabled.toInstant(),
        rs.getLong("last_used_step"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }

  /** Converts to the type the PostgreSQL driver maps to TIMESTAMPTZ. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
