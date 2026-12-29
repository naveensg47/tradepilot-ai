package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.execution.manager.PlanSeed;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.adopted.StrategyTrades;
import ai.tradepilot.signal.basis.StrategyRecord;
import ai.tradepilot.signal.basis.StrategyRecordReader;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.StrategyPlan;
import ai.tradepilot.signal.decision.TradeHorizon;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.reentry.StopOuts;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: an adopted strategy's decision beside the AI's own for the same candle, and
 * what its trades came to (ADR-0136).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class AdoptedStrategyTradesIT {

  private static final String SYMBOL = "SLOTUSD";
  private static final Instant OPEN = Instant.parse("2026-11-01T00:00:00Z");
  private static final Instant CLOSED = OPEN.plusSeconds(7200);

  @Autowired private StrategyTrades trades;
  @Autowired private StrategyRecordReader records;
  @Autowired private DecisionRepository decisions;
  @Autowired private TradeManagementRepository plans;
  @Autowired private StopOuts stopOuts;
  @Autowired private JdbcClient jdbc;

  private UUID user;
  private long adopted;

  /** One account with an adopted swing strategy. */
  @BeforeEach
  void setUp() {
    user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@slot.example.com")
        .update();
    adopted = adopt("c1");
  }

  /** Leaves the database as other tests expect it. */
  @AfterEach
  void cleanUp() {
    jdbc.sql("DELETE FROM trade WHERE symbol = 'SLOTUSD'").update();
    jdbc.sql("DELETE FROM pre_trade_check WHERE user_id = :u").param("u", user).update();
    jdbc.sql("DELETE FROM signal WHERE symbol = 'SLOTUSD'").update();
    jdbc.sql("DELETE FROM analysis_run WHERE symbol = 'SLOTUSD'").update();
    jdbc.sql("DELETE FROM adopted_strategy WHERE symbol = 'SLOTUSD'").update();
    jdbc.sql("DELETE FROM app_user WHERE id = :u").param("u", user).update();
  }

  @Test
  void aSlotsDecisionIsStoredBesideTheAisOwnOfTheSameCandle() {
    Instant key = OPEN.plusMillis(3);
    decisions.save(decision(OPEN));
    Decision saved = decisions.save(decision(key));

    assertThat(decisions.exists(SYMBOL, Timeframe.H1, OPEN)).isTrue();
    assertThat(decisions.exists(SYMBOL, Timeframe.H1, key)).isTrue();
    assertThat(decisions.exists(SYMBOL, Timeframe.H1, OPEN.plusMillis(2))).isFalse();
    PlanSeed seed = plans.seed(saved.id()).orElseThrow();
    assertThat(seed.fromStrategy()).isTrue();
    assertThat(seed.timeStopBars()).isEqualTo(60);
    assertThat(seed.timeframe()).isEqualTo(Timeframe.H1);
  }

  @Test
  void countsWhatTheStrategysTradesCameTo() {
    assertThat(trades.results(List.of(), ExchangeVenue.TESTNET)).isEmpty();
    assertThat(trades.results(List.of(adopted), ExchangeVenue.TESTNET)).isEmpty();
    assertThat(trades.marketTaken(SYMBOL)).isFalse();

    closed(trade(OPEN), "TAKE_PROFIT", "4.50");
    closed(trade(OPEN.plusSeconds(3600)), "STOP_LOSS", "-2.25");
    trade(OPEN.plusSeconds(10800));

    assertThat(trades.marketTaken(SYMBOL)).isTrue();
    assertThat(trades.results(List.of(adopted), ExchangeVenue.TESTNET))
        .singleElement()
        .satisfies(r -> {
          assertThat(r.adoptedStrategyId()).isEqualTo(adopted);
          assertThat(r.open()).isEqualTo(1);
          assertThat(r.closed()).isEqualTo(2);
          assertThat(r.wins()).isEqualTo(1);
          assertThat(r.pnl()).isEqualByComparingTo("2.25");
        });
    assertThat(stopOuts.since(SYMBOL, OPEN)).as("tested without a second try").isEmpty();
  }

  @Test
  void addsUpTheTradesOfEveryStrategyAndOfTheAi() {
    assertThat(records.all(user, ExchangeVenue.TESTNET)).isEmpty();

    closed(trade(OPEN), "TAKE_PROFIT", "4.50");
    closed(trade(OPEN.plusSeconds(3600)), "STOP_LOSS", "-2.25");
    // Stopped and adopted again: still the same strategy.
    jdbc.sql("UPDATE adopted_strategy SET retired_at = now() WHERE id = :id")
        .param("id", adopted)
        .update();
    adopted = adopt("c1");
    closed(trade(OPEN.plusSeconds(10800)), "TAKE_PROFIT", "1.00");
    closed(aiTrade(OPEN.plusSeconds(14400)), "STOP_LOSS", "-3.00");
    closed(aiTrade(OPEN.plusSeconds(18000)), "BREAK_EVEN", "0.00");
    // Still waiting for its entry, so it counts for nothing yet.
    trade(OPEN.plusSeconds(21600));

    assertThat(records.all(user, ExchangeVenue.TESTNET))
        .usingRecursiveFieldByFieldElementComparator(
            RecursiveComparisonConfiguration.builder()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .build())
        .containsExactly(
            new StrategyRecord(
                StrategyNickname.of(TradingStyle.SWING, "c1"),
                StrategyRecord.Source.ADOPTED,
                SYMBOL,
                TradingStyle.SWING,
                3,
                2,
                new BigDecimal("3.25")),
            new StrategyRecord(
                "Strong move carrying on",
                StrategyRecord.Source.AI,
                SYMBOL,
                TradingStyle.SWING,
                2,
                0,
                new BigDecimal("-3.00")));
    assertThat(records.all(UUID.randomUUID(), ExchangeVenue.TESTNET))
        .as("another account")
        .isEmpty();
    assertThat(trades.results(List.of(adopted), ExchangeVenue.TESTNET))
        .singleElement()
        .satisfies(r -> {
          assertThat(r.adoptedStrategyId()).isEqualTo(adopted);
          assertThat(r.closed()).isEqualTo(3);
          assertThat(r.wins()).isEqualTo(2);
        });
  }

  /** A trade the AI found itself. */
  private long aiTrade(Instant key) {
    long id = trade(key);
    jdbc.sql(
            "UPDATE signal SET adopted_strategy_id = NULL, strategy_candidate = NULL,"
                + " break_even_at_r = NULL, time_stop_bars = NULL WHERE analysis_run_id ="
                + " (SELECT decision_id FROM trade WHERE id = :id)")
        .param("id", id)
        .update();
    return id;
  }

  /** Puts a strategy in use and returns the adoption's id. */
  private long adopt(String candidate) {
    return jdbc.sql(
            "INSERT INTO adopted_strategy (user_id, symbol, style, candidate_id, strategy,"
                + " adopted_at) VALUES (:user, 'SLOTUSD', 'SWING', :candidate, '{}'::jsonb, now())"
                + " RETURNING id")
        .param("user", user)
        .param("candidate", candidate)
        .query(Long.class)
        .single();
  }

  /** Ends a trade. */
  private void closed(long trade, String reason, String pnl) {
    jdbc.sql(
            "UPDATE trade SET status = 'CLOSED', closed_at = :at, exit_reason = :reason, pnl ="
                + " :pnl WHERE id = :id")
        .param("at", CLOSED.atOffset(ZoneOffset.UTC))
        .param("reason", reason)
        .param("pnl", new BigDecimal(pnl))
        .param("id", trade)
        .update();
  }

  /** A trade of the strategy waiting for its entry, with the rows it needs. */
  private long trade(Instant key) {
    long decision = decisions.save(decision(key)).id();
    long check =
        jdbc.sql(
                "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                    + " allowed_risk_pct, checked_at, trading_mode) VALUES (:d, :u, TRUE,"
                    + " 'ACTIVE', '[]'::jsonb, 1, now(), 'EXCHANGE') RETURNING id")
            .param("d", decision)
            .param("u", user)
            .query(Long.class)
            .single();
    return jdbc.sql(
            "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction,"
                + " status, client_order_id, contracts, filled_contracts, planned_entry,"
                + " stop_price, take_profit_price, risk_pct, entry_expires_at, created_at,"
                + " updated_at) VALUES (:c, :d, :u, 'SLOTUSD', 'LONG', 'WAITING_FOR_ENTRY', :cid,"
                + " 1, 0, 100, 90, 120, 1, now() + interval '1 hour', now(), now())"
                + " RETURNING id")
        .param("c", check)
        .param("d", decision)
        .param("u", user)
        .param("cid", "tp-slot-" + check)
        .query(Long.class)
        .single();
  }

  /** A buy the adopted strategy made. */
  private Decision decision(Instant key) {
    BigDecimal entry = new BigDecimal("100");
    BigDecimal stop = new BigDecimal("90");
    BigDecimal target = new BigDecimal("120");
    BigDecimal equity = new BigDecimal("10000");
    TradeSignal signal =
        new TradeSignal(
                Direction.LONG,
                SetupType.MOMENTUM_CONTINUATION,
                4,
                new TradeLevels(
                    entry, stop, target, target, target, BigDecimal.TEN, new BigDecimal("2"), null),
                new PositionSizer()
                    .size(entry, stop, BigDecimal.ONE, equity, BigDecimal.ONE, new BigDecimal("5")),
                equity,
                SignalTracking.created(),
                null)
            .withStrategy(new StrategyPlan(adopted, "c1", BigDecimal.ZERO, 60))
            .withHorizon(new TradeHorizon(TradingStyle.SWING, Timeframe.H1, BigDecimal.TEN));
    return new Decision(
        null,
        SYMBOL,
        Timeframe.H1,
        key,
        key.plusSeconds(3605),
        entry,
        null,
        null,
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        new SetupJudgement(
            true,
            Direction.LONG,
            SetupType.MOMENTUM_CONTINUATION,
            4,
            "-",
            "Agree.",
            List.of(),
            "Trading with the strategy."),
        null,
        null,
        signal);
  }
}
