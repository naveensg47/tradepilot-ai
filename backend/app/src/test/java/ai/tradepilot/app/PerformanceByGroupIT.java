package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.journal.performance.ClosedTrade;
import ai.tradepilot.journal.performance.JdbcPerformanceSource;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * U08 against real PostgreSQL (ADR-0055 amendment 1): each closed trade carries the side and the
 * kind of market recorded by the read that decided it, and a trade whose read recorded no market
 * kind is still in the report, not dropped by the join.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Transactional
@Import(PostgresTestContainer.class)
class PerformanceByGroupIT {

  /** An instrument no other test uses, so the rows here are the only ones read. */
  private static final String SYMBOL = "PERFGRPUSD";

  @Autowired private JdbcClient jdbc;
  @Autowired private JdbcPerformanceSource source;

  @Autowired private ai.tradepilot.backtest.forward.DecisionAudit audit;

  @Test
  void decisionAuditScopesTradesAndCountsMissingSlots() {
    UUID owner = user();
    decision(9881, "TRENDING_UP");
    trade(check(9881, owner), 9881, owner, "LONG", "12.5");
    var report = audit.report(owner, SYMBOL, 7, ExchangeVenue.TESTNET);
    assertThat(report.fills()).hasSize(1);
    assertThat(report.fills().getFirst().net()).isEqualTo(12.5);
    assertThat(audit.report(UUID.randomUUID(), SYMBOL, 7, ExchangeVenue.TESTNET).fills()).isEmpty();
    assertThat(audit.report(owner, SYMBOL, 7, ExchangeVenue.LIVE).fills()).isEmpty();
    assertThat(report.slots().size()).isBetween(1728, 2016);
    assertThat(report.slots().getFirst().state()).isEqualTo("NO_BAR");
    assertThat(report.slots().getLast().state()).isEqualTo("PENDING");
  }

  @Test
  void readsTheMarketKindOfTheDecidingReadAndKeepsTradesWithout() {
    UUID user = user();
    decision(9881, "TRENDING_UP");
    decision(9882, null);
    trade(check(9881, user), 9881, user, "LONG", "12.5");
    trade(check(9882, user), 9882, user, "SHORT", "-4");

    List<ClosedTrade> trades = source.closedTrades(user, ExchangeVenue.TESTNET, null);

    assertThat(trades).extracting(ClosedTrade::direction).containsExactly("LONG", "SHORT");
    assertThat(trades)
        .as("the read without a market kind keeps its trade, with no kind")
        .extracting(ClosedTrade::regime)
        .containsExactly("TRENDING_UP", null);
  }

  /** A user row. */
  private UUID user() {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", id)
        .param("email", id + "@perf.example.com")
        .update();
    return id;
  }

  /**
   * A stored 15m read over an hour ago, with the market kind the classifier gave it (or none). Each
   * id gets its own candle: a market has one read per candle.
   */
  private void decision(long id, String regime) {
    jdbc.sql(
            "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
                + " close_price, outcome, regime) VALUES (:id, :symbol, '15m',"
                + " date_trunc('second', now()) - make_interval(mins => 75 + 15 * CAST(:id % 10 AS int)),"
                + " date_trunc('second', now()) - make_interval(mins => 60 + 15 * CAST(:id % 10 AS int)), 100, 'SIGNAL', :regime)")
        .param("id", id)
        .param("symbol", SYMBOL)
        .param("regime", regime)
        .update();
  }

  /** An allowed check of a decision. */
  private long check(long decision, UUID user) {
    return jdbc.sql(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (:d, :u, true,"
                + " 'ACTIVE', CAST('[]' AS jsonb), 1, now(), 'EXCHANGE') RETURNING id")
        .param("d", decision)
        .param("u", user)
        .query(Long.class)
        .single();
  }

  /** A closed trade with its side and result. */
  private void trade(long check, long decision, UUID user, String side, String pnl) {
    jdbc.sql(
            "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction,"
                + " status, client_order_id, contracts, filled_contracts, planned_entry,"
                + " stop_price, take_profit_price, risk_pct, entry_expires_at, created_at,"
                + " updated_at, opened_at, closed_at, exit_reason, pnl, fees) VALUES (:c, :d, :u,"
                + " :symbol, :side, 'CLOSED', :coid, 1, 1, 100, :stop, :tp, 1, now(), now(),"
                + " now(), now() - interval '30 min', now() - make_interval(mins => 9890 - CAST(:d AS int)),"
                + " 'MANUAL', CAST(:pnl AS numeric), 0.1)")
        .param("c", check)
        .param("d", decision)
        .param("u", user)
        .param("symbol", SYMBOL)
        .param("side", side)
        .param("stop", "LONG".equals(side) ? 99 : 101)
        .param("tp", "LONG".equals(side) ? 103 : 97)
        .param("coid", "perfgrp-" + check)
        .param("pnl", pnl)
        .update();
  }
}
