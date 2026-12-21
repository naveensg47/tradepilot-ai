package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.exchange.ExchangeCredentialLock;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link TradingAccountRepository}.
 *
 * <p><b>Table {@code trading_account}</b> (Flyway V11). Why it exists: sending real orders is a
 * deliberate choice per account, kept across restarts. Paper is the default; a partial unique index
 * lets only one account use the exchange key until per-user keys arrive in Phase 4. Column {@code
 * venue} (Flyway V62, ADR-0109) holds which Delta account, testnet or real, the owner trades on.
 */
@Repository
public class JdbcTradingAccountRepository implements TradingAccountRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradingAccountRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public TradingMode modeOf(UUID userId) {
    return jdbc.sql("SELECT mode FROM trading_account WHERE user_id = :user")
        .param("user", userId)
        .query(String.class)
        .optional()
        .map(TradingMode::valueOf)
        .orElse(TradingMode.PAPER);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<UUID> exchangeAccount() {
    return jdbc.sql("SELECT user_id FROM trading_account WHERE mode = 'EXCHANGE'")
        .query(UUID.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void setMode(UUID userId, TradingMode mode, Instant at) {
    jdbc.sql(
            "INSERT INTO trading_account (user_id, mode, changed_at) VALUES (:user, :mode, :at)"
                + " ON CONFLICT (user_id) DO UPDATE SET mode = :mode, changed_at = :at")
        .param("user", userId)
        .param("mode", mode.name())
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public ExchangeVenue venueOf(UUID userId) {
    return jdbc.sql("SELECT venue FROM trading_account WHERE user_id = :user")
        .param("user", userId)
        .query(String.class)
        .optional()
        .map(ExchangeVenue::valueOf)
        .orElse(ExchangeVenue.TESTNET);
  }

  /** {@inheritDoc} */
  @Override
  public void setVenue(UUID userId, ExchangeVenue venue, Instant at) {
    jdbc.sql(
            "INSERT INTO trading_account (user_id, mode, changed_at, venue, venue_changed_at)"
                + " VALUES (:user, 'PAPER', :at, :venue, :at)"
                + " ON CONFLICT (user_id) DO UPDATE SET venue = :venue, venue_changed_at = :at")
        .param("user", userId)
        .param("venue", venue.name())
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  /**
   * {@inheritDoc}
   *
   * <p>Takes {@link ExchangeCredentialLock}; it is released when the caller's transaction ends.
   */
  @Override
  public void lockCredentials() {
    jdbc.sql(ExchangeCredentialLock.TAKE_SQL).query((rs, n) -> 1).list();
  }
}
