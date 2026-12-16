package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.discipline.TradeLedger;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The open trades the shared risk cap (ADR-0061) reads, against PostgreSQL: an open exchange trade
 * comes back with its side and risk through the autopilot ledger.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class SharedRiskLedgerIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeLedger ledger;

  @Test
  void openTradesComeWithSideAndRisk() throws Exception {
    UUID user = me(signUp("shared-risk@example.com"));
    openTrade(user, 9401);

    assertThat(ledger.openTrades(user))
        .containsExactly(
            new TradeLedger.OpenTrade("XAUTUSD", Direction.SHORT, new java.math.BigDecimal("1.5")));
    // Other tests share the database and expect no open trade.
    jdbc.update(
        "UPDATE trade SET status = 'CLOSED', exit_reason = 'MANUAL', closed_at = now()"
            + " WHERE client_order_id LIKE 'sr-%'");
    // AuthFlowIT counts every live refresh token in the shared database.
    jdbc.update("UPDATE refresh_token SET revoked_at = now() WHERE user_id = ?", user);
  }

  /** A decision, its passed check and an open gold sell risking 1.5%. */
  /** The database keeps one live trade per account and market (V42, ADR-0075). */
  @Test
  void aSecondLiveTradeInTheSameMarketIsRefused() throws Exception {
    UUID user = me(signUp("one-per-market@example.com"));
    openTrade(user, 9402);
    assertThatThrownBy(() -> openTrade(user, 9403)).isInstanceOf(DuplicateKeyException.class);
    jdbc.update(
        "UPDATE trade SET status = 'CLOSED', exit_reason = 'MANUAL', closed_at = now()"
            + " WHERE client_order_id LIKE 'sr-%'");
    // Once the first is closed, a new trade in that market is fine.
    openTrade(user, 9404);
    jdbc.update(
        "UPDATE trade SET status = 'CLOSED', exit_reason = 'MANUAL', closed_at = now()"
            + " WHERE client_order_id LIKE 'sr-%'");
    jdbc.update("UPDATE refresh_token SET revoked_at = now() WHERE user_id = ?", user);
  }

  private void openTrade(UUID user, long decisionId) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (?, 'XAUTUSD', '5m',"
            + " now() - (? * interval '1 hour'), now(), 3660, 'SKIPPED', 'TEST')",
        decisionId,
        decisionId);
    Long checkId =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (?, ?, true, 'ACTIVE', '[]',"
                + " 1.5, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            decisionId,
            user);
    jdbc.update(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, risk_pct, entry_expires_at, created_at, updated_at, opened_at)"
            + " VALUES (?, ?, ?, 'XAUTUSD', 'SHORT', 'OPEN', ?, 5, 5, 3660, 3670, 3640, 1.5,"
            + " now(), now(), now(), now())",
        checkId,
        decisionId,
        user,
        "sr-" + checkId);
  }

  /** Signs up and logs in; returns the Authorization header value. */
  private String signUp(String email) throws Exception {
    String body = "{\"email\":\"" + email + "\",\"password\":\"correct horse battery\"}";
    mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isCreated());
    String login =
        mvc.perform(
                post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return "Bearer " + JsonPath.read(login, "$.accessToken");
  }

  /** The account id behind a token. */
  private UUID me(String bearer) throws Exception {
    String me =
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return UUID.fromString(JsonPath.read(me, "$.id"));
  }
}
