package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.notification.feed.AlertFeed;
import ai.tradepilot.notification.feed.Cursor;
import ai.tradepilot.notification.feed.DisciplineStep;
import ai.tradepilot.notification.feed.FeedSource;
import ai.tradepilot.notification.feed.TradeStep;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
 * Telegram alerts against a real database (Flyway V29, ADR-0050): the change feed over the audit
 * tables, the cursors, and the Settings › Alerts endpoints.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class AlertFlowIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeRepository trades;
  @Autowired private AlertFeed feed;

  /**
   * Other tests in the shared database count live refresh tokens, so the sessions opened here are
   * closed again.
   */
  @AfterEach
  void logOutTestUsers() {
    jdbc.update(
        "UPDATE refresh_token SET revoked_at = now() WHERE revoked_at IS NULL AND user_id IN"
            + " (SELECT id FROM app_user WHERE email LIKE 'alerts-%@example.com')");
  }

  @Test
  void feedReadsFirstFillTargetHitsClosesAndStateChanges() throws Exception {
    signUpAndLogIn("alerts-feed@example.com");
    UUID user =
        jdbc.queryForObject(
            "SELECT id FROM app_user WHERE email = 'alerts-feed@example.com'", UUID.class);
    Cursor tradeHead = feed.head(FeedSource.TRADE_STEPS);
    Cursor disciplineHead = feed.head(FeedSource.DISCIPLINE);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    long tradeId = openTrade(user, now);

    trades.appendEvent(tradeId, TradeEventType.SENT, "Sent", now);
    trades.appendEvent(tradeId, TradeEventType.FILLED, "Entry filled: 1 contract", now);
    trades.appendEvent(tradeId, TradeEventType.FILLED, "Entry filled: 3 contracts", now);
    trades.appendEvent(
        tradeId, TradeEventType.PARTIAL_EXIT, "Target 1 (2340) reached at 2340.", now);
    trades.appendEvent(tradeId, TradeEventType.CLOSED, "Closed", now);

    List<TradeStep> steps = feed.tradeSteps(tradeHead, 20);
    assertThat(steps)
        .as("only the first fill counts as opened; SENT is not an alert")
        .extracting(TradeStep::type)
        .containsExactly("FILLED", "PARTIAL_EXIT", "CLOSED");
    assertThat(steps.getFirst().symbol()).isEqualTo("XAUTUSD");
    assertThat(steps.getFirst().direction()).isEqualTo("SHORT");
    assertThat(feed.tradeSteps(new Cursor(steps.getLast().eventId(), null), 20)).isEmpty();

    jdbc.update(
        "INSERT INTO discipline_event (user_id, event_type, reason, detail, occurred_at)"
            + " VALUES (?, 'STATE_CHANGED', 'COOLDOWN', 'Two losses in a row', now()),"
            + " (?, 'SETTING_APPLIED', 'dailyLossPct', 'x', now()),"
            + " (?, 'STATE_CHANGED', 'ACTIVE', 'All clear', now())",
        user,
        user,
        user);
    List<DisciplineStep> events = feed.discipline(disciplineHead, 20);
    assertThat(events).extracting(DisciplineStep::reason).containsExactly("COOLDOWN", "ACTIVE");
    assertThat(events.getLast().previousState()).isEqualTo("COOLDOWN");
  }

  @Test
  void cursorsSurviveARestart() {
    feed.saveCursor(FeedSource.READY_FIRED, new Cursor(12, Instant.parse("2026-12-14T09:00:00Z")));
    feed.saveCursor(FeedSource.READY_FIRED, new Cursor(13, Instant.parse("2026-12-14T09:05:00Z")));

    assertThat(feed.cursor(FeedSource.READY_FIRED))
        .contains(new Cursor(13, Instant.parse("2026-12-14T09:05:00Z")));
  }

  @Test
  void settingsListEveryAlertAndSwitchThem() throws Exception {
    String bearer = "Bearer " + signUpAndLogIn("alerts-settings@example.com");

    mvc.perform(get("/api/v1/alerts/settings")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/alerts/settings").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(false))
        .andExpect(jsonPath("$.alerts.length()").value(11))
        .andExpect(jsonPath("$.alerts[0].key").value("tradeOpened"))
        .andExpect(jsonPath("$.alerts[?(@.key=='gamePlan')].enabled").value(true));
    mvc.perform(
            put("/api/v1/alerts/settings")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"readyArmed\":true,\"tradeOpened\":false}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.alerts[?(@.key=='readyArmed')].enabled").value(true))
        .andExpect(jsonPath("$.alerts[?(@.key=='tradeOpened')].enabled").value(false));
    mvc.perform(
            put("/api/v1/alerts/settings")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"nope\":true}}"))
        .andExpect(status().isBadRequest());
    mvc.perform(post("/api/v1/alerts/test").header("Authorization", bearer))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("TELEGRAM")));
  }

  /** Stores an open gold short with its decision and discipline check. */
  private long openTrade(UUID user, Instant now) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (9201, 'XAUTUSD', '15m', now(), now(),"
            + " 2345, 'SKIPPED', 'TEST')");
    Long checkId =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (9201, ?, true, 'ACTIVE',"
                + " '[]', 0.5, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            user);
    ManagedTrade draft =
        new ManagedTrade(
            null,
            checkId,
            9201,
            user,
            "XAUTUSD",
            Direction.SHORT,
            TradeStatus.PLACING,
            "tp-alert-" + checkId,
            null,
            0,
            0,
            null,
            new BigDecimal("2345"),
            new BigDecimal("2352"),
            new BigDecimal("2330"),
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
    trades.update(
        saved
            .sized(3, new BigDecimal("0.01"), new BigDecimal("12.5"), new BigDecimal("1000"), now)
            .withExchangeOrderId(888, now)
            .opened(3, new BigDecimal("2345"), now));
    trades.update(
        trades
            .find(saved.id())
            .orElseThrow()
            .closed(
                new BigDecimal("2330"),
                new BigDecimal("0.4"),
                new BigDecimal("4.1"),
                ExitReason.TAKE_PROFIT,
                null,
                now));
    return saved.id();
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
