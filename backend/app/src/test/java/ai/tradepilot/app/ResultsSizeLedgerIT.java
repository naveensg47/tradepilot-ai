package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.execution.ledger.ExchangeTradeLedger;
import ai.tradepilot.execution.precheck.PaperTradeLedger;
import ai.tradepilot.risk.results.TradeResult;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The closed trades sizing by recent results reads (ADR-0138, V75), against PostgreSQL. Everything
 * is rolled back, because the tests share one database.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
@Transactional
class ResultsSizeLedgerIT {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ExchangeTradeLedger exchange;
  @Autowired private PaperTradeLedger paper;

  @Test
  void resultsComeNewestFirstPerUnitOfRiskWithTheirType() {
    UUID user = user();
    closedTrade(user, 9701, "BREAKOUT", null, "-2", "4", null, 3);
    closedTrade(user, 9702, "BREAKOUT", "SWING", "3", "2", "0.5", 2);
    closedTrade(user, 9703, "MULTI_DAY_BREAKOUT", null, "-9", "3", "1", 1);
    closedTrade(user, 9704, "RANGE_TRIAL", "INTRADAY", "-1", "1", "1", 1);

    assertThat(exchange.recentResults(user, "XAUTUSD", 10))
        .extracting(TradeResult::style)
        .containsExactly(TradingStyle.SWING, null);
    assertThat(exchange.recentResults(user, "XAUTUSD", 10))
        .extracting(r -> r.resultR().doubleValue())
        .containsExactly(1.5, -0.5);
    assertThat(exchange.recentResults(user, "BTCUSD", 10)).isEmpty();
    assertThat(paper.recentResults(user, "XAUTUSD", 10)).isEmpty();
  }

  /** The "no size increase after a loss" rule sees the risk before the cut for recent results. */
  @Test
  void theLastTradesRiskIsGivenBeforeTheCut() {
    UUID user = user();
    closedTrade(user, 9711, "BREAKOUT", "SCALP", "-1", "2", "0.5", 1);

    assertThat(exchange.recentClosed(user, 1).getFirst().riskPct()).isEqualByComparingTo("1.5");
  }

  /**
   * ADR-0146: a one-contract trial trade neither makes nor ends a losing streak, but is counted.
   */
  @Test
  void theSidewaysTrialStaysOutOfTheLosingStreakButNotOutOfTheMoney() {
    UUID user = user();
    closedTrade(user, 9721, "BREAKOUT", "SCALP", "-1", "2", null, 3);
    closedTrade(user, 9722, "RANGE_TRIAL", "INTRADAY", "0.5", "1", null, 1);

    assertThat(exchange.recentClosed(user, 5))
        .extracting(t -> t.pnl().doubleValue())
        .containsExactly(-1.0);
    assertThat(exchange.realizedPnlSince(user, Instant.now().minus(Duration.ofDays(1))))
        .isEqualByComparingTo("-0.5");
  }

  /** ADR-0149: the trend rule's size after a loss looks at its own last trade, not a newer one. */
  @Test
  void theLastTrendTradeIsFoundBehindNewerTrades() {
    UUID user = user();
    closedTrade(user, 9741, "MULTI_DAY_BREAKOUT", "SWING", "-2", "2", null, 30);
    closedTrade(user, 9742, "BREAKOUT", "SCALP", "1", "1", null, 1);

    assertThat(exchange.lastTrendTrade(user))
        .hasValueSatisfying(t -> assertThat(t.pnl()).isEqualByComparingTo("-2"));
    assertThat(paper.lastTrendTrade(user)).isEmpty();
  }

  /** ADR-0146: the shared risk cap sees the little an open trial trade really risks. */
  @Test
  void anOpenTrialTradeCountsWithItsRealRisk() {
    UUID user = user();
    closedTrade(user, 9731, "RANGE_TRIAL", "INTRADAY", "1", "2", null, 1);
    jdbc.update(
        "UPDATE trade SET status = 'OPEN', closed_at = NULL, pnl = NULL, equity_at_entry = 1000"
            + " WHERE user_id = ?",
        user);

    assertThat(exchange.openTrades(user).getFirst().riskPct()).isEqualByComparingTo("0.2");
  }

  /** An account of its own. */
  private UUID user() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
            + " VALUES (?, ?, 'x', 'USER', 'ACTIVE', now())",
        id,
        id + "@example.com");
    return id;
  }

  /** A gold trade at 0.75% risk that closed some hours ago. */
  private void closedTrade(
      UUID user,
      long decision,
      String setup,
      String style,
      String pnl,
      String riskAmount,
      String share,
      int hoursAgo) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome) VALUES (?, 'XAUTUSD', '5m', now() - (? * interval '1 hour'),"
            + " now(), 3660, 'SIGNAL')",
        decision,
        decision);
    jdbc.update(
        "INSERT INTO signal (analysis_run_id, symbol, timeframe, direction, setup_type,"
            + " conviction, entry_price, stop_price, target1_price, target2_price, target3_price,"
            + " risk_per_unit, reward_to_risk, size_contracts, risk_amount, notional, leverage,"
            + " capped_by_leverage, reference_equity, status, created_at, trading_style,"
            + " style_timeframe, style_atr) VALUES (?, 'XAUTUSD', '5m', 'SHORT', ?, 4, 3660, 3670,"
            + " 3650, 3645, 3640, 10, 2, 5, 1, 1, 1, false, 100, 'NEW', now(), ?, ?, ?)",
        decision,
        setup,
        style,
        style == null ? null : "1h",
        style == null ? null : BigDecimal.TEN);
    Long check =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode, results_share) VALUES (?, ?, true,"
                + " 'ACTIVE', '[]', 0.75, now(), 'EXCHANGE', ?) RETURNING id",
            Long.class,
            decision,
            user,
            share == null ? null : new BigDecimal(share));
    jdbc.update(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, risk_pct, risk_amount, pnl, exit_reason, entry_expires_at,"
            + " created_at, updated_at, opened_at, closed_at) VALUES (?, ?, ?, 'XAUTUSD', 'SHORT',"
            + " 'CLOSED', ?, 5, 5, 3660, 3670, 3640, 0.75, ?, ?, 'MANUAL', now(), now(), now(),"
            + " now(), now() - (? * interval '1 hour'))",
        check,
        decision,
        user,
        "rs-" + check,
        new BigDecimal(riskAmount),
        new BigDecimal(pnl),
        hoursAgo);
  }
}
