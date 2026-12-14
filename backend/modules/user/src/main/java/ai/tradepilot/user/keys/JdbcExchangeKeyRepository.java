package ai.tradepilot.user.keys;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link ExchangeKeyRepository} on table {@code exchange_api_key}
 * (Flyway V33). Why the table exists is on {@link ExchangeKey}.
 */
@Repository
public class JdbcExchangeKeyRepository implements ExchangeKeyRepository {

  private static final String COLUMNS =
      "user_id, api_key_cipher, api_secret_cipher, key_hint, created_at";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcExchangeKeyRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ExchangeKey> find(UUID userId) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM exchange_api_key WHERE user_id = :user")
        .param("user", userId)
        .query(JdbcExchangeKeyRepository::mapRow)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ExchangeKey> findActive() {
    // trading_account belongs to the execution module; it is only read here, to pick whose key
    // signs, so the user module does not need a compile dependency on execution.
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM exchange_api_key k"
                + " WHERE EXISTS (SELECT 1 FROM trading_account t"
                + "   WHERE t.user_id = k.user_id AND t.mode = 'EXCHANGE')"
                + " OR NOT EXISTS (SELECT 1 FROM trading_account WHERE mode = 'EXCHANGE')"
                + " ORDER BY created_at DESC LIMIT 1")
        .query(JdbcExchangeKeyRepository::mapRow)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void save(ExchangeKey key) {
    jdbc.sql(
            "INSERT INTO exchange_api_key ("
                + COLUMNS
                + ")"
                + " VALUES (:user, :key, :secret, :hint, :at)"
                + " ON CONFLICT (user_id) DO UPDATE SET api_key_cipher = EXCLUDED.api_key_cipher,"
                + " api_secret_cipher = EXCLUDED.api_secret_cipher,"
                + " key_hint = EXCLUDED.key_hint, created_at = EXCLUDED.created_at")
        .param("user", key.userId())
        .param("key", key.apiKeyCipher())
        .param("secret", key.apiSecretCipher())
        .param("hint", key.keyHint())
        .param("at", key.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean delete(UUID userId) {
    return jdbc.sql("DELETE FROM exchange_api_key WHERE user_id = :user")
            .param("user", userId)
            .update()
        == 1;
  }

  /** Maps one result row. */
  private static ExchangeKey mapRow(ResultSet rs, int rowNum) throws SQLException {
    return new ExchangeKey(
        rs.getObject("user_id", UUID.class),
        rs.getString("api_key_cipher"),
        rs.getString("api_secret_cipher"),
        rs.getString("key_hint"),
        rs.getTimestamp("created_at").toInstant());
  }
}
