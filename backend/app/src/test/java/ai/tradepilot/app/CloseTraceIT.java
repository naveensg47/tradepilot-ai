package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.journal.trace.CloseStage;
import ai.tradepilot.journal.trace.CloseTrace;
import ai.tradepilot.journal.trace.CloseTrace.Path;
import ai.tradepilot.journal.trace.CloseTraceService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * R11 against real PostgreSQL: the close trace's SQL reads the real schema, keeps a fired idea's
 * decision out of the closes, follows it to its own check and order, and shows only this account's
 * checks and orders.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class CloseTraceIT {

  /** An instrument no other test uses, so the rows here are the only ones read. */
  private static final String SYMBOL = "TRACEUSD";

  @Autowired private JdbcClient jdbc;
  @Autowired private CloseTraceService service;

  /**
   * Removes this test's rows: its signals are bare SQL rows without an AI plan, which other tests
   * that load every recent signal into the domain model would refuse.
   */
  @AfterEach
  void removeRows() {
    jdbc.sql("DELETE FROM trade WHERE symbol = :s").param("s", SYMBOL).update();
    jdbc.sql("DELETE FROM pre_trade_check WHERE decision_id BETWEEN 9761 AND 9764").update();
    jdbc.sql("DELETE FROM ready_trade WHERE symbol = :s").param("s", SYMBOL).update();
    jdbc.sql("DELETE FROM analysis_run WHERE symbol = :s").param("s", SYMBOL).update();
  }

  @Test
  void tracesEachCloseAndTheIdeasItArmedToWhereTheyEnded() {
    UUID user = user();
    UUID other = user();
    // 1 h ago: no setup. 30 min ago: a signal the account traded. 15 min ago: the AI passed but
    // armed two ideas; one expired, one fired, was vetoed for this account and sent but not
    // filled for another. Orders are stored already ended, so no background job acts on them.
    decision(9761, 60, "SKIPPED", "NO_CODE_SETUP");
    decision(9762, 30, "SIGNAL", null);
    decision(9763, 15, "SKIPPED", "LOW_CONVICTION");
    decision(9764, 10, "SIGNAL", null);
    long check = check(9762, user, true, "[]");
    trade(check, 9762, user, "CLOSED", 2);
    idea(9763, "EXPIRED", null);
    idea(9763, "FIRED", 9764L);
    check(9764, user, false, "[{\"code\":\"DAILY_LOSS\"},{\"code\":\"RISK_TOO_SMALL\"}]");
    long otherCheck = check(9764, other, true, "[]");
    trade(otherCheck, 9764, other, "CANCELLED", 0);

    List<CloseTrace> traces = service.lastHours(user, SYMBOL, 2);

    assertThat(traces)
        .as("newest close first; the fired idea's decision is not a close")
        .extracting(CloseTrace::decisionId)
        .containsExactly(9763L, 9762L, 9761L);
    assertThat(traces.get(2).paths()).extracting(Path::stage).containsExactly(CloseStage.NOT_READ);
    assertThat(traces.get(1).paths()).extracting(Path::stage).containsExactly(CloseStage.FILLED);
    List<Path> passed = traces.get(0).paths();
    assertThat(passed)
        .extracting(Path::stage)
        .containsExactly(CloseStage.PASSED, CloseStage.EXPIRED, CloseStage.VETOED);
    assertThat(passed.get(2).reason()).isEqualTo("DAILY_LOSS,RISK_TOO_SMALL");
    assertThat(traces.get(0).aiLatencyMs()).isEqualTo(1200);

    // The other account sees its own order on the same idea.
    assertThat(service.lastHours(other, SYMBOL, 2).get(0).paths().get(2).stage())
        .isEqualTo(CloseStage.NOT_FILLED);
  }

  /** A user row. */
  private UUID user() {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", id)
        .param("email", id + "@trace.example.com")
        .update();
    return id;
  }

  /** A stored 15m read whose candle closed this many minutes ago, read 3 s after. */
  private void decision(long id, int minutesAgo, String outcome, String skipReason) {
    jdbc.sql(
            "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
                + " close_price, outcome, skip_reason, ai_latency_ms) VALUES (:id, :symbol, '15m',"
                + " date_trunc('second', now()) - make_interval(mins => :ago + 15),"
                + " date_trunc('second', now()) - make_interval(mins => :ago) + interval '3 s',"
                + " 100, :outcome, :reason, 1200)")
        .param("id", id)
        .param("symbol", SYMBOL)
        .param("ago", minutesAgo)
        .param("outcome", outcome)
        .param("reason", skipReason)
        .update();
  }

  /** A trade-map idea armed by a read. */
  private void idea(long source, String status, Long firedDecision) {
    jdbc.sql(
            "INSERT INTO ready_trade (symbol, source_decision_id, direction, setup_type,"
                + " conviction, trigger_price, stop_price, target1_price, target2_price,"
                + " target3_price, atr, price_at_arming, reason, created_at, expires_at, status,"
                + " closed_at, closed_detail, fired_decision_id) VALUES (:symbol, :source, 'LONG',"
                + " 'BREAKOUT', 4, 101, 99, 103, 104, 105, 1, 100, 'test', now() - interval '14"
                + " min', now() + interval '30 min', :status, now() - interval '11 min', 'test',"
                + " :fired)")
        .param("symbol", SYMBOL)
        .param("source", source)
        .param("status", status)
        .param("fired", firedDecision)
        .update();
  }

  /** An account's check of a decision. */
  private long check(long decision, UUID user, boolean allowed, String vetoes) {
    return jdbc.sql(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (:d, :u, :allowed,"
                + " 'ACTIVE', CAST(:vetoes AS jsonb), 1, now(), 'EXCHANGE') RETURNING id")
        .param("d", decision)
        .param("u", user)
        .param("allowed", allowed)
        .param("vetoes", vetoes)
        .query(Long.class)
        .single();
  }

  /** An account's order for a decision, already ended. */
  private void trade(long check, long decision, UUID user, String status, long filled) {
    jdbc.sql(
            "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction,"
                + " status, client_order_id, contracts, filled_contracts, planned_entry,"
                + " stop_price, take_profit_price, risk_pct, entry_expires_at, created_at,"
                + " updated_at, opened_at, closed_at, exit_reason) VALUES (:c, :d, :u, :symbol,"
                + " 'LONG', :status, :coid, 2, :filled, 100, 99, 103, 1, now(), now(), now(),"
                + " CASE WHEN :filled > 0 THEN now() END, now(),"
                + " CASE WHEN :status = 'CLOSED' THEN 'MANUAL' END)")
        .param("c", check)
        .param("d", decision)
        .param("u", user)
        .param("symbol", SYMBOL)
        .param("status", status)
        .param("coid", "trace-" + check)
        .param("filled", filled)
        .update();
  }
}
