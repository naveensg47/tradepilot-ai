package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.risk.discipline.UnresolvedEntries;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Unconfirmed entries the panic summary names (IR-13), against PostgreSQL: an UNCONFIRMED trade of
 * the account is listed in plain words, a closed one and another account's are not.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class UnresolvedEntriesIT {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private UnresolvedEntries unresolved;

  @Test
  void listsOnlyTheAccountsUnconfirmedEntries() {
    UUID user = user("unresolved-a@example.com");
    UUID other = user("unresolved-b@example.com");
    trade(user, 9901, "UNCONFIRMED", "BTCUSD");
    trade(user, 9902, "CLOSED", "XAUTUSD");
    trade(other, 9903, "UNCONFIRMED", "XAUTUSD");

    assertThat(unresolved.describe(user)).singleElement().asString().startsWith("BTCUSD buy 2");
    assertThat(unresolved.describe(UUID.randomUUID())).isEmpty();

    // Other tests share the database: settle these rows.
    jdbc.update(
        "UPDATE trade SET status = 'CLOSED', exit_reason = 'MANUAL', closed_at = now()"
            + " WHERE client_order_id LIKE 'ue-%'");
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

  /** A decision, its check and a trade in the given status. */
  private void trade(UUID user, long decisionId, String status, String symbol) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (?, ?, '5m',"
            + " now() - (? * interval '1 hour'), now(), 100, 'SKIPPED', 'TEST')",
        decisionId,
        symbol,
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
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, risk_pct, entry_expires_at, created_at, updated_at, closed_at,"
            + " exit_reason) VALUES (?, ?, ?, ?, 'LONG', ?, ?, 2, 0, 100, 99, 103, 1, now(), now(),"
            + " now(), CASE WHEN ? = 'CLOSED' THEN now() END,"
            + " CASE WHEN ? = 'CLOSED' THEN 'MANUAL' END)",
        checkId,
        decisionId,
        user,
        symbol,
        status,
        "ue-" + checkId,
        status,
        status);
  }
}
