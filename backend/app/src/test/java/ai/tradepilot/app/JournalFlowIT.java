package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.signal.review.TraderTradeNotes;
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
 * Trade journal notes (ADR-0056, Flyway V32) and the performance report (ADR-0055) on a real closed
 * trade, through HTTP against PostgreSQL. Also checks the nightly review reads the note.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class JournalFlowIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TraderTradeNotes reviewNotes;

  @Test
  void noteATradeAndSeeItInTheReportAndReview() throws Exception {
    String bearer = signUp("journal@example.com");
    UUID user = me(bearer);
    long trade = closedTrade(user, 9101, "-12.40");

    mvc.perform(
            put("/api/v1/journal/trades/" + trade + "/note")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"Stopped by the CPI spike\",\"tags\":[\"News\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tags[0]").value("news"));
    mvc.perform(
            get("/api/v1/journal/notes?tradeIds=" + trade + ",999999")
                .header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].note").value("Stopped by the CPI spike"));

    assertThat(
            reviewNotes.linesBetween(
                user, Instant.now().minusSeconds(60), Instant.now().plusSeconds(5)))
        .contains("BTCUSD LONG closed -12.40: Stopped by the CPI spike [news]");

    mvc.perform(get("/api/v1/reports/performance?period=all").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trades").value(1))
        .andExpect(jsonPath("$.losses").value(1))
        .andExpect(jsonPath("$.netPnl").value(-12.4));

    String other = signUp("journal-other@example.com");
    mvc.perform(
            put("/api/v1/journal/trades/" + trade + "/note")
                .header("Authorization", other)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"mine now\",\"tags\":[]}"))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/journal/trades/" + trade + "/note").header("Authorization", other))
        .andExpect(status().isNoContent());

    mvc.perform(
            put("/api/v1/journal/trades/" + trade + "/note")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"\",\"tags\":[]}"))
        .andExpect(status().isNoContent());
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

  /** A decision, its passed check and a closed trade with this result. */
  private long closedTrade(UUID user, long decisionId, String pnl) {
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
    return jdbc.queryForObject(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, risk_pct, entry_expires_at, created_at, updated_at, opened_at,"
            + " closed_at, pnl, fees, risk_amount, equity_at_entry)"
            + " VALUES (?, ?, ?, 'BTCUSD', 'LONG', 'CLOSED', ?, 5, 5, 96000, 95000, 99000, 0.5,"
            + " now(), now(), now(), now() - interval '1 hour', now(), ?::numeric, 0.6, 20, 1000)"
            + " RETURNING id",
        Long.class,
        checkId,
        decisionId,
        user,
        "jn-" + checkId,
        pnl);
  }
}
