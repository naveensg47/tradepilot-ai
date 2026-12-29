package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.journal.execution.ExecutionSource;
import ai.tradepilot.journal.performance.PerformanceSource;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Mode-aware reports (R10) against PostgreSQL: the account's mode is read (paper without a row),
 * and an entry sent before the period but filled in it is linked to the period, not recounted.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class ModeAwareReportsIT {

  private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ExecutionSource execution;
  @Autowired private PerformanceSource performance;

  @Test
  void readsTheModeAndLinksDelayedFills() {
    UUID user = user("mode-reports@example.com");
    assertThat(execution.mode(user)).isEqualTo("PAPER");
    assertThat(performance.mode(user)).isEqualTo("PAPER");
    jdbc.update(
        "INSERT INTO trading_account (user_id, mode, changed_at) VALUES (?, 'EXCHANGE', now())",
        user);
    try {
      assertThat(execution.mode(user)).isEqualTo("EXCHANGE");
    } finally {
      // Other tests share the database and its start-up owner check: no stray exchange account.
      jdbc.update("DELETE FROM trading_account WHERE user_id = ?", user);
    }

    Instant since = NOW.minus(1, ChronoUnit.DAYS);
    // Sent two days ago, filled an hour ago: belongs to its send period, linked to this one.
    trade(user, 9801, NOW.minus(2, ChronoUnit.DAYS), NOW.minus(1, ChronoUnit.HOURS));
    // Sent and filled in this period: counted normally, not as a delayed fill.
    trade(user, 9802, NOW.minus(3, ChronoUnit.HOURS), NOW.minus(2, ChronoUnit.HOURS));
    // Sent and filled before the period: not linked.
    trade(user, 9803, NOW.minus(3, ChronoUnit.DAYS), NOW.minus(2, ChronoUnit.DAYS));

    assertThat(execution.filledFromEarlier(user, ExchangeVenue.TESTNET, since)).isEqualTo(1);
    assertThat(execution.trades(user, ExchangeVenue.TESTNET, since))
        .extracting(t -> t.id())
        .hasSize(1);
    assertThat(execution.filledFromEarlier(user, ExchangeVenue.TESTNET, null)).isZero();
  }

  /** A user row. */
  private UUID user(String email) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
            + " VALUES (?, ?, 'x', 'USER', 'ACTIVE', now())",
        id,
        email);
    return id;
  }

  /** A closed trade sent at {@code sent} whose entry filled at {@code opened}. */
  private void trade(UUID user, long decisionId, Instant sent, Instant opened) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (?, 'BTCUSD', '5m',"
            + " now() - (? * interval '1 hour'), now(), 100, 'SKIPPED', 'TEST')",
        decisionId,
        decisionId);
    Long checkId =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (?, ?, true, 'ACTIVE', '[]',"
                + " 1, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            decisionId,
            user);
    jdbc.update(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, entry_price,"
            + " stop_price, take_profit_price, risk_pct, entry_expires_at, created_at, updated_at,"
            + " opened_at, closed_at, exit_reason) VALUES (?, ?, ?, 'BTCUSD', 'LONG', 'CLOSED', ?,"
            + " 2, 2, 100, 100, 99, 103, 1, ?, ?, ?, ?, ?, 'MANUAL')",
        checkId,
        decisionId,
        user,
        "mr-" + checkId,
        java.sql.Timestamp.from(sent),
        java.sql.Timestamp.from(sent),
        java.sql.Timestamp.from(opened),
        java.sql.Timestamp.from(opened),
        java.sql.Timestamp.from(opened.plusSeconds(60)));
  }
}
