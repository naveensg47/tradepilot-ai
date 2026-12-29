package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeRepository;
import ai.tradepilot.signal.reentry.StopOut;
import ai.tradepilot.signal.reentry.StopOuts;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Re-entry after a wick stop-out (ADR-0060, Flyway V34) against PostgreSQL: a stopped trade is
 * found, gets exactly one re-entry, and is not offered again.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class ReEntryStoreIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private StopOuts stopOuts;
  @Autowired private ReadyTradeRepository readyTrades;

  @Test
  void aStoppedTradeGetsOneReEntry() throws Exception {
    UUID user = me(signUp("reentry@example.com"));
    long trade = stoppedTrade(user, 9301);
    Instant since = Instant.now().minusSeconds(600);

    List<StopOut> outs = stopOuts.since("XAUTUSD", since);
    assertThat(outs).extracting(StopOut::tradeId).containsExactly(trade);
    assertThat(outs.get(0).stop()).isEqualTo(3650.0);

    ArmedTrade reEntry = reEntry(9301);
    assertThat(readyTrades.saveReEntry(reEntry, trade, "wick", Instant.now())).isPresent();
    assertThat(readyTrades.saveReEntry(reEntry, trade, "wick", Instant.now())).isEmpty();
    assertThat(stopOuts.since("XAUTUSD", since)).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM ready_trade WHERE re_entry_of_trade = ?", String.class, trade))
        .isEqualTo("FIRED");
  }

  @Test
  void aTestnetStopIsMovedBackToTheRealMarketsPrices() throws Exception {
    UUID user = me(signUp("reentry-shift@example.com"));
    long trade = stoppedTrade(user, 9302);
    // The testnet traded 6 points under the real market when this trade was opened. On the other
    // market, so the gold test of this class does not see it.
    jdbc.update("UPDATE trade SET price_shift = -6, symbol = 'BTCUSD' WHERE id = ?", trade);

    assertThat(stopOuts.since("BTCUSD", Instant.now().minusSeconds(600)))
        .singleElement()
        .satisfies(o -> assertThat(o.stop()).isEqualTo(3656.0));
  }

  /** A re-entry idea for the stopped gold buy. */
  private static ArmedTrade reEntry(long decisionId) {
    Instant now = Instant.now();
    return new ArmedTrade(
        null,
        "XAUTUSD",
        decisionId,
        new ReadyTrade(
            Direction.LONG,
            SetupType.TREND_PULLBACK,
            4,
            3654,
            3644,
            3665,
            3672,
            3680,
            15,
            "Re-entry: a wick to 3646 took the stop at 3650 and the price closed back at 3654."),
        4,
        10,
        3654,
        now,
        now.plusSeconds(900));
  }

  /** A decision, its passed check and a gold buy closed at its stop. */
  private long stoppedTrade(UUID user, long decisionId) {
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
                + " 0.5, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            decisionId,
            user);
    return jdbc.queryForObject(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, risk_pct, entry_expires_at, created_at, updated_at, opened_at,"
            + " closed_at, pnl, fees, risk_amount, equity_at_entry, exit_reason)"
            + " VALUES (?, ?, ?, 'XAUTUSD', 'LONG', 'CLOSED', ?, 5, 5, 3660, 3650, 3680, 0.5,"
            + " now(), now(), now(), now() - interval '10 minutes', now() - interval '2 minutes',"
            + " -5, 0.2, 5, 200, 'STOP_LOSS') RETURNING id",
        Long.class,
        checkId,
        decisionId,
        user,
        "re-" + checkId);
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
