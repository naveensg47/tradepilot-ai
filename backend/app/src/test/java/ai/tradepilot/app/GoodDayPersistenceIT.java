package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.execution.ledger.ExchangeTradeLedger;
import ai.tradepilot.execution.precheck.PaperTradeLedger;
import ai.tradepilot.risk.discipline.DisciplineEvent;
import ai.tradepilot.risk.discipline.DisciplineEventType;
import ai.tradepilot.risk.discipline.DisciplineRepository;
import ai.tradepilot.risk.discipline.DisciplineState;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Durable good-day activation (IR-18) against PostgreSQL: the peak running profit of the day's real
 * trades in close order, and the good-day event written once however many writers race.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class GoodDayPersistenceIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ExchangeTradeLedger exchange;
  @Autowired private DisciplineRepository repository;
  @Autowired private PaperTradeLedger paper;

  @Test
  void thePeakFollowsTheTradesInCloseOrder() throws Exception {
    UUID user = me(signUp("good-day-peak@example.com"));
    Instant since = Instant.now().minus(3, ChronoUnit.HOURS);
    closedTrade(user, 9701, "250", 150);
    closedTrade(user, 9702, "-120", 100);
    closedTrade(user, 9703, "40", 50);

    // +250, then +130, then +170: the day peaked at +250 even though it ends at +170.
    assertThat(exchange.realizedPnlSince(user, since)).isEqualByComparingTo("170");
    assertThat(exchange.peakRealizedPnlSince(user, since)).isEqualByComparingTo("250");
    // A day of losses only peaks at zero.
    assertThat(exchange.peakRealizedPnlSince(UUID.randomUUID(), since)).isEqualByComparingTo("0");
    // The paper ledger's query runs too (no paper trades here, so zero).
    assertThat(paper.peakRealizedPnlSince(user, since)).isEqualByComparingTo("0");
    jdbc.update("UPDATE refresh_token SET revoked_at = now() WHERE user_id = ?", user);
  }

  /** ADR-0053 am. 1: a reached loss limit stays known, a day locked for its trades does not. */
  @Test
  void theLowestPointAndTheReasonOfALockAreRead() throws Exception {
    UUID user = me(signUp("day-low@example.com"));
    Instant since = Instant.now().minus(3, ChronoUnit.HOURS);
    closedTrade(user, 9711, "-120", 150);
    closedTrade(user, 9712, "300", 100);

    assertThat(exchange.lowestRealizedPnlSince(user, since)).isEqualByComparingTo("-120");
    assertThat(paper.lowestRealizedPnlSince(user, since)).isEqualByComparingTo("0");

    String tradesUsed = "trades for today are used.";
    lock(user, "All 4 " + tradesUsed);
    assertThat(locked(user, since, tradesUsed)).isFalse();
    lock(user, "Today's loss reached your limit.");
    assertThat(locked(user, since, tradesUsed)).isTrue();
    jdbc.update("UPDATE refresh_token SET revoked_at = now() WHERE user_id = ?", user);
  }

  /** Writes a change to "locked for the day" with its explanation. */
  private void lock(UUID user, String why) {
    repository.append(
        new DisciplineEvent(
            null,
            user,
            DisciplineEventType.STATE_CHANGED,
            DisciplineState.LOCKED_FOR_DAY.name(),
            why,
            Instant.now()));
  }

  /** Whether the day was locked for a reason that does not end with the given text. */
  private boolean locked(UUID user, Instant since, String except) {
    return repository.enteredStateSince(user, DisciplineState.LOCKED_FOR_DAY, since, except);
  }

  @Test
  void racingWritersStoreTheGoodDayOnce() throws Exception {
    UUID user = me(signUp("good-day-race@example.com"));
    Instant since = Instant.now().minus(1, ChronoUnit.HOURS);
    int writers = 8;
    ExecutorService pool = Executors.newFixedThreadPool(writers);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Boolean>> results = new ArrayList<>();
    for (int i = 0; i < writers; i++) {
      results.add(
          pool.submit(() -> {
            start.await();
            return repository.appendOnceSince(
                new DisciplineEvent(
                    null,
                    user,
                    DisciplineEventType.GOOD_DAY_PROTECTED,
                    "GOOD_DAY",
                    "test",
                    Instant.now()),
                since);
          }));
    }
    start.countDown();
    int written = 0;
    for (Future<Boolean> r : results) {
      written += r.get() ? 1 : 0;
    }
    pool.shutdown();

    assertThat(written).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM discipline_event WHERE user_id = ? AND event_type ="
                    + " 'GOOD_DAY_PROTECTED'",
                Integer.class,
                user))
        .isEqualTo(1);
    jdbc.update("UPDATE refresh_token SET revoked_at = now() WHERE user_id = ?", user);
  }

  /** A real trade closed {@code minutesAgo} with the given profit. */
  private void closedTrade(UUID user, long decisionId, String pnl, int minutesAgo) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (?, 'BTCUSD', '5m',"
            + " now() - (? * interval '1 hour'), now(), 90000, 'SKIPPED', 'TEST')",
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
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, risk_pct, entry_expires_at, created_at, updated_at, opened_at,"
            + " closed_at, exit_reason, pnl) VALUES (?, ?, ?, 'BTCUSD', 'LONG', 'CLOSED', ?, 1, 1,"
            + " 90000, 89000, 92000, 1, now(), now(), now(), now(),"
            + " now() - (? * interval '1 minute'), 'TAKE_PROFIT', CAST(? AS NUMERIC))",
        checkId,
        decisionId,
        user,
        "gd-" + checkId,
        minutesAgo,
        pnl);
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
