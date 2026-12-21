package ai.tradepilot.user.keys;

import ai.tradepilot.common.exchange.ExchangeCredentialLock;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL implementation of {@link ExchangeKeyRepository} on table {@code exchange_api_key}
 * (Flyway V33, one key per Delta account since V62). Why the table exists is on {@link
 * ExchangeKey}.
 */
@Repository
public class JdbcExchangeKeyRepository implements ExchangeKeyRepository {

  private static final String COLUMNS =
      "user_id, venue, api_key_cipher, api_secret_cipher, key_hint, created_at";

  private final JdbcClient jdbc;
  private final ExchangeOwner owner;

  /**
   * @param jdbc client bound to the application data source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   */
  public JdbcExchangeKeyRepository(JdbcClient jdbc, ExchangeOwner owner) {
    this.owner = owner;
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ExchangeKey> find(UUID userId, ExchangeVenue venue) {
    return jdbc.sql(
            "SELECT " + COLUMNS + " FROM exchange_api_key WHERE user_id = :user AND venue = :venue")
        .param("user", userId)
        .param("venue", venue.name())
        .query(JdbcExchangeKeyRepository::mapRow)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ExchangeKey> findActive(ExchangeVenue venue) {
    return owner.id().flatMap(id -> find(id, venue));
  }

  /**
   * {@inheritDoc}
   *
   * <p>Only the owner's key signs orders, so only the owner is checked: its own mode on the Delta
   * account in use, and any live trade on that Delta account (every live trade was sent with the
   * owner's key for its account). The key of the account not in use can change while the other
   * trades (ADR-0109).
   */
  @Override
  public void requireMutable(UUID userId, ExchangeVenue venue) {
    if (owner.is(userId)
        && jdbc.sql(
                """
                SELECT EXISTS (SELECT 1 FROM trading_account
                        WHERE user_id = :user AND mode = 'EXCHANGE' AND venue = :venue)
                    OR EXISTS (SELECT 1 FROM trade WHERE venue = :venue AND status IN
                        ('PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN'))
                """)
            .param("user", userId)
            .param("venue", venue.name())
            .query(Boolean.class)
            .single()) {
      throw new ExchangeKeyException(
          ExchangeKeyException.Reason.UNAVAILABLE,
          "Switch to paper and resolve outstanding exchange trades before changing credentials.");
    }
  }

  @Override
  public void save(ExchangeKey key) {
    jdbc.sql(
            "INSERT INTO exchange_api_key ("
                + COLUMNS
                + ")"
                + " VALUES (:user, :venue, :key, :secret, :hint, :at)"
                + " ON CONFLICT (user_id, venue) DO UPDATE SET api_key_cipher = EXCLUDED.api_key_cipher,"
                + " api_secret_cipher = EXCLUDED.api_secret_cipher,"
                + " key_hint = EXCLUDED.key_hint, created_at = EXCLUDED.created_at")
        .param("user", key.userId())
        .param("venue", key.venue().name())
        .param("key", key.apiKeyCipher())
        .param("secret", key.apiSecretCipher())
        .param("hint", key.keyHint())
        .param("at", key.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean delete(UUID userId, ExchangeVenue venue) {
    return jdbc.sql("DELETE FROM exchange_api_key WHERE user_id = :user AND venue = :venue")
            .param("user", userId)
            .param("venue", venue.name())
            .update()
        == 1;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Holds {@link ExchangeCredentialLock} from the check to the write, in one transaction.
   */
  @Override
  @Transactional
  public void saveIfMutable(ExchangeKey key) {
    lockCredentials();
    requireMutable(key.userId(), key.venue());
    save(key);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Holds {@link ExchangeCredentialLock} from the check to the delete, in one transaction.
   */
  @Override
  @Transactional
  public boolean deleteIfMutable(UUID userId, ExchangeVenue venue) {
    lockCredentials();
    requireMutable(userId, venue);
    return delete(userId, venue);
  }

  /** Waits for, then holds, the credential lock until the transaction ends. */
  private void lockCredentials() {
    jdbc.sql(ExchangeCredentialLock.TAKE_SQL).query((rs, n) -> 1).list();
  }

  /** Maps one result row. */
  private static ExchangeKey mapRow(ResultSet rs, int rowNum) throws SQLException {
    return new ExchangeKey(
        rs.getObject("user_id", UUID.class),
        ExchangeVenue.valueOf(rs.getString("venue")),
        rs.getString("api_key_cipher"),
        rs.getString("api_secret_cipher"),
        rs.getString("key_hint"),
        rs.getTimestamp("created_at").toInstant());
  }
}
