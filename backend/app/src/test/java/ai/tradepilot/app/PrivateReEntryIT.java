package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.backtest.dayreplay.DayPlan;
import ai.tradepilot.backtest.dayreplay.DayReplaySource;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.execution.precheck.DecisionAudience;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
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
 * Re-entries stay with the account whose trade was stopped (IR-10), against PostgreSQL: the
 * decision a re-entry fires is for that account only, and the day replay shows the re-entry plan to
 * that account and not to another, while shared plans from market reads are shown to both.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class PrivateReEntryIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ReadyTradeRepository readyTrades;
  @Autowired private DecisionAudience audience;
  @Autowired private DayReplaySource replay;

  @Test
  void aReEntryBelongsToTheStoppedTradesAccountOnly() throws Exception {
    UUID owner = me(signUp("reentry-owner@example.com"));
    UUID other = me(signUp("reentry-other@example.com"));
    long stopped = stoppedTrade(owner, 9801);
    decision(9802);
    decision(9803);

    ArmedTrade reEntry = readyTrades.saveReEntry(idea(9801), stopped, "wick", Instant.now()).get();
    readyTrades.linkDecision(reEntry.id(), 9802);
    ArmedTrade shared = readyTrades.save(idea(9801));
    readyTrades.linkDecision(shared.id(), 9803);

    assertThat(audience.onlyFor(9802)).contains(owner);
    assertThat(audience.onlyFor(9803)).as("a market read is for everyone").isEmpty();
    assertThat(audience.onlyFor(424242)).isEmpty();

    Instant from = Instant.now().minusSeconds(3600);
    Instant to = Instant.now().plusSeconds(60);
    assertThat(replay.plans(owner, "BTCUSD", from, to))
        .extracting(DayPlan::id)
        .contains(reEntry.id(), shared.id());
    assertThat(replay.plans(other, "BTCUSD", from, to))
        .extracting(DayPlan::id)
        .contains(shared.id())
        .doesNotContain(reEntry.id());

    jdbc.update("UPDATE ready_trade SET status = 'EXPIRED' WHERE id = ?", shared.id());
    jdbc.update(
        "UPDATE refresh_token SET revoked_at = now() WHERE user_id IN (?, ?)", owner, other);
  }

  /** A plan on Bitcoin, from the given read. */
  private static ArmedTrade idea(long decisionId) {
    Instant now = Instant.now();
    return new ArmedTrade(
        null,
        "BTCUSD",
        decisionId,
        new ReadyTrade(
            Direction.LONG,
            SetupType.TREND_PULLBACK,
            4,
            90100,
            89900,
            90400,
            90600,
            90800,
            15,
            "Re-entry after a wick."),
        4,
        50,
        90100,
        now,
        now.plusSeconds(900));
  }

  /** A stored decision with the given id. */
  private void decision(long id) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (?, 'BTCUSD', '5m',"
            + " now() - (? * interval '1 hour'), now(), 90000, 'SKIPPED', 'TEST')",
        id,
        id);
  }

  /** A decision, its passed check and a Bitcoin buy closed at its stop. */
  private long stoppedTrade(UUID user, long decisionId) {
    decision(decisionId);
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
            + " VALUES (?, ?, ?, 'BTCUSD', 'LONG', 'CLOSED', ?, 5, 5, 90000, 89900, 90400, 0.5,"
            + " now(), now(), now(), now() - interval '10 minutes', now() - interval '2 minutes',"
            + " -5, 0.2, 5, 200, 'STOP_LOSS') RETURNING id",
        Long.class,
        checkId,
        decisionId,
        user,
        "pr-" + checkId);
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
