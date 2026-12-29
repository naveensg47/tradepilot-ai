package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.execution.ledger.ExchangeTradeLedger;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * Phase 2c against a real database (Flyway V11): the trade store and its audit log, the exchange
 * ledger the discipline layer counts, and the trading-mode and trades endpoints.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class TradeFlowIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeRepository trades;
  @Autowired private ExchangeTradeLedger ledger;

  @Test
  void storesFollowsAndCountsARealTrade() throws Exception {
    String bearer = "Bearer " + signUpAndLogIn("trader@example.com");
    UUID user =
        jdbc.queryForObject(
            "SELECT id FROM app_user WHERE email = 'trader@example.com'", UUID.class);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (9001, 'BTCUSD', '1h', now(), now(),"
            + " 96000, 'SKIPPED', 'TEST')");
    Long checkId =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (9001, ?, true, 'ACTIVE', '[]',"
                + " 0.5, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            user);

    ManagedTrade draft =
        new ManagedTrade(
            null,
            checkId,
            9001,
            user,
            "BTCUSD",
            Direction.LONG,
            TradeStatus.PLACING,
            "tp-" + checkId,
            null,
            0,
            0,
            null,
            new BigDecimal("96000"),
            new BigDecimal("95000"),
            new BigDecimal("99000"),
            null,
            null,
            null,
            null,
            new BigDecimal("0.5"),
            null,
            null,
            null,
            null,
            now.plusSeconds(3600),
            now,
            null,
            null,
            now);
    ManagedTrade saved = trades.insert(draft).orElseThrow();
    assertThat(trades.insert(draft)).as("one trade per check").isEmpty();
    assertThat(ledger.openSymbols(user)).containsExactly("BTCUSD");

    ManagedTrade open =
        saved
            .sized(50, new BigDecimal("0.001"), new BigDecimal("50"), new BigDecimal("10000"), now)
            .withExchangeOrderId(777, now)
            .opened(50, new BigDecimal("96000"), now);
    // The event detail is NOT NULL. Force the second statement to fail after the state write.
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> trades.updateWithEvent(open, TradeEventType.FILLED, null, now))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    assertThat(trades.find(saved.id()).orElseThrow().status()).isEqualTo(TradeStatus.PLACING);
    assertThat(trades.events(saved.id())).isEmpty();
    trades.updateWithEvent(open, TradeEventType.FILLED, "Entry filled", now);
    trades.update(
        open.closed(
            new BigDecimal("94990"),
            new BigDecimal("1.1"),
            new BigDecimal("-51.6"),
            ExitReason.STOP_LOSS,
            null,
            now.plusSeconds(60)));

    assertThat(trades.findLive()).isEmpty();
    assertThat(ledger.entriesSince(user, now.minusSeconds(5))).isEqualTo(1);
    assertThat(ledger.realizedPnlSince(user, now.minusSeconds(5))).isEqualByComparingTo("-51.6");
    assertThat(ledger.recentClosed(user, 5))
        .singleElement()
        .satisfies(t -> assertThat(t.isLoss()).isTrue());

    mvc.perform(get("/api/v1/autopilot/trades").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].status").value("CLOSED"))
        .andExpect(jsonPath("$[0].exitReason").value("STOP_LOSS"));
    mvc.perform(get("/api/v1/autopilot/trades/" + saved.id()).header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.events[0].type").value("FILLED"));

    // AI Insights finds the trade by its decision, for its own account only.
    assertThat(trades.byDecisions(user, List.of(9001L, 1L)))
        .hasSize(1)
        .hasEntrySatisfying(9001L, t -> assertThat(t.exitPrice()).isEqualByComparingTo("94990"));
    assertThat(trades.byDecisions(UUID.randomUUID(), List.of(9001L))).isEmpty();
    assertThat(trades.byDecisions(user, List.of())).isEmpty();

    // ADR-0117: a finished trade is found by the moment it ended (now + 60 s), not when it started.
    Instant ended = now.plusSeconds(60);
    assertThat(trades.recent(user, new TimeRange(ended, ended.plusSeconds(1)), 50)).hasSize(1);
    assertThat(trades.recent(user, new TimeRange(null, ended), 50)).isEmpty();
    mvc.perform(
            get("/api/v1/autopilot/checks")
                .param("from", now.minusSeconds(60).toString())
                .param("to", now.plusSeconds(60).toString())
                .header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray());
    // A trade still running is listed whatever the range.
    jdbc.update("UPDATE trade SET status = 'OPEN', closed_at = NULL WHERE id = ?", saved.id());
    TimeRange longAgo = new TimeRange(now.minusSeconds(7200), now.minusSeconds(3600));
    assertThat(trades.recent(user, longAgo, 50)).hasSize(1);
    jdbc.update("UPDATE trade SET status = 'CLOSED', closed_at = now() WHERE id = ?", saved.id());
    assertThat(trades.recent(user, longAgo, 50)).isEmpty();

    // ADR-0053: an entry that expired unfilled uses up none of the day's trades; a part fill does.
    insertEndedEntry(user, 9002, "EXPIRED", 0);
    insertEndedEntry(user, 9003, "CANCELLED", 0);
    assertThat(ledger.entriesSince(user, now.minusSeconds(5))).isEqualTo(1);
    insertEndedEntry(user, 9004, "EXPIRED", 3);
    assertThat(ledger.entriesSince(user, now.minusSeconds(5))).isEqualTo(2);
  }

  /** Inserts a decision, its passed check and a trade that ended with this status. */
  private void insertEndedEntry(UUID user, long decisionId, String status, int filled) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (?, 'BTCUSD', '1h',"
            + " now() - (? * interval '1 hour'), now(), 96000, 'SKIPPED', 'TEST')",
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
    jdbc.update(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, risk_pct, entry_expires_at, created_at, updated_at)"
            + " VALUES (?, ?, ?, 'BTCUSD', 'LONG', ?, ?, 5, ?, 96000, 95000, 99000, 0.5, now(),"
            + " now(), now())",
        checkId,
        decisionId,
        user,
        status,
        "tp-" + checkId,
        filled);
  }

  @Test
  void paperIsTheDefaultAndExchangeNeedsAKey() throws Exception {
    String bearer = "Bearer " + signUpAndLogIn("paper@example.com");

    mvc.perform(get("/api/v1/autopilot/mode").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mode").value("PAPER"))
        .andExpect(jsonPath("$.exchangeAvailable").value(false));
    mvc.perform(
            put("/api/v1/autopilot/mode")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"EXCHANGE\"}"))
        .andExpect(status().isConflict());
    mvc.perform(get("/api/v1/autopilot/exchange").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.error").value("Only the designated exchange owner can view the wallet."))
        .andExpect(jsonPath("$.positions").isEmpty());
    mvc.perform(get("/api/v1/autopilot/exchange")).andExpect(status().isUnauthorized());
  }

  /** Signs up and returns an access token. */
  private String signUpAndLogIn(String email) throws Exception {
    String credentials = "{\"email\":\"" + email + "\",\"password\":\"correct horse battery\"}";
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials))
        .andExpect(status().isCreated());
    String login =
        mvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(login, "$.accessToken");
  }
}
