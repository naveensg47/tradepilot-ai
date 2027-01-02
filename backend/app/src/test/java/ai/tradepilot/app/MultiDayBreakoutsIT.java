package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.manager.ExitPlan;
import ai.tradepilot.execution.manager.ManagementStage;
import ai.tradepilot.execution.manager.PlanSeed;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.multiday.MultiDayBreakouts;
import ai.tradepilot.signal.multiday.MultiDayRepository;
import ai.tradepilot.signal.multiday.MultiDaySettings;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.pipeline.MarketHoursSettings;
import ai.tradepilot.signal.reentry.StopOuts;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V71 and a multi-day breakout (ADR-0130) from stored candles to its
 * stored signal, its exit plan and its strategy name.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class MultiDayBreakoutsIT {

  private static final String SYMBOL = "MDAYUSD";
  private static final Instant START = Instant.parse("2026-11-01T00:00:00Z");

  @Autowired private MultiDayRepository repository;
  @Autowired private MultiDaySettings configured;
  @Autowired private CandleRepository candles;
  @Autowired private DecisionRepository decisions;
  @Autowired private TradeManagementRepository plans;
  @Autowired private StrategyBasisReader strategies;
  @Autowired private StopOuts stopOuts;
  @Autowired private JdbcClient jdbc;

  /** Leaves the database as other tests expect it. */
  @AfterEach
  void cleanUp() {
    jdbc.sql(
            "DELETE FROM trade_management WHERE trade_id IN (SELECT id FROM trade WHERE symbol ="
                + " 'MDAYUSD')")
        .update();
    jdbc.sql("DELETE FROM trade WHERE symbol = 'MDAYUSD'").update();
    jdbc.sql(
            "DELETE FROM pre_trade_check WHERE decision_id IN (SELECT id FROM analysis_run WHERE"
                + " symbol = 'MDAYUSD')")
        .update();
    jdbc.sql("DELETE FROM signal WHERE symbol = 'MDAYUSD'").update();
    jdbc.sql("DELETE FROM analysis_run WHERE symbol = 'MDAYUSD'").update();
    jdbc.sql("DELETE FROM app_user WHERE email LIKE '%@mday.example.com'").update();
    jdbc.sql("DELETE FROM candle WHERE symbol = 'MDAYUSD'").update();
    jdbc.sql("DELETE FROM multi_day_switch").update();
  }

  @Test
  void theConfiguredRuleIsTheTestedOneAndRunsOneOnEachMarket() {
    assertThat(configured.symbols()).containsExactly("BTCUSD", "XAUTUSD");
    assertThat(configured.maxOpen()).isEqualTo(2);
    assertThat(configured.lookbackHours()).isEqualTo(120);
    assertThat(configured.trendDays()).isEqualTo(50);
    assertThat(configured.rangeDays()).isEqualTo(14);
    assertThat(configured.stopRanges()).isEqualByComparingTo("1");
    assertThat(configured.targetShare()).isEqualByComparingTo("2");
    assertThat(configured.joinHours()).isEqualTo(24);
  }

  @Test
  void keepsTheSwitch() {
    assertThat(repository.findEnabled()).isEmpty();
    repository.saveEnabled(true, START);
    repository.saveEnabled(false, START);
    assertThat(repository.findEnabled()).contains(false);
  }

  @Test
  void aBreakoutIsStoredNamedAndManagedAsAMultiDayTrade() {
    assertThat(repository.lastSignal(SYMBOL)).isEmpty();
    Decision signal = breakout();
    assertThat(repository.lastSignal(SYMBOL)).contains(signal.decidedAt());

    Decision stored = decisions.findById(signal.id()).orElseThrow();
    assertThat(stored.signal().setupType()).isEqualTo(SetupType.MULTI_DAY_BREAKOUT);
    StrategyBasis basis = strategies.byDecision(List.of(signal.id())).get(signal.id());
    assertThat(basis.line()).isEqualTo("5-day breakout (Fixed rule, not the AI)");
    PlanSeed seed = plans.seed(signal.id()).orElseThrow();
    assertThat(seed.fixedRulePlan()).isEqualTo(ExitPlan.MULTI_DAY);

    long trade = trade(signal.id());
    assertThat(repository.marketTaken(SYMBOL)).isTrue();
    assertThat(repository.open()).isEqualTo(1);
    assertThat(repository.lastClosed(SYMBOL)).isEmpty();
    plans.save(plan(trade));
    assertThat(plans.find(trade).orElseThrow().plan()).isEqualTo(ExitPlan.MULTI_DAY);

    Instant ended = START.plus(Duration.ofDays(20));
    jdbc.sql(
            "UPDATE trade SET status = 'CLOSED', closed_at = :at, exit_reason = 'STOP_LOSS' WHERE"
                + " id = :id")
        .param("at", ended.atOffset(ZoneOffset.UTC))
        .param("id", trade)
        .update();
    assertThat(repository.marketTaken(SYMBOL)).isFalse();
    assertThat(repository.open()).isZero();
    assertThat(repository.lastClosed(SYMBOL)).contains(ended);
    assertThat(stopOuts.since(SYMBOL, START)).as("no quick second try").isEmpty();
  }

  /** Stores quiet candles and a breakout, runs the rule on them and returns its signal. */
  private Decision breakout() {
    MultiDaySettings settings =
        new MultiDaySettings(true, List.of(SYMBOL), 0, 0, 0, 0, null, null, null, 24);
    List<Candle> history = new ArrayList<>();
    for (int hour = 0; hour < settings.candlesNeeded() - 1; hour++) {
      history.add(candle(hour, "105", "95", "100"));
    }
    history.add(candle(history.size(), "106", "99", "105.5"));
    candles.upsertAll(history);
    Candle newest = history.getLast();

    InstrumentCatalog instruments = mock(InstrumentCatalog.class);
    when(instruments.get(SYMBOL))
        .thenReturn(
            new Instrument(
                1,
                SYMBOL,
                "perpetual_futures",
                new BigDecimal("0.5"),
                new BigDecimal("0.001"),
                true));
    ExchangeGateway exchange = mock(ExchangeGateway.class);
    when(exchange.isTestnet()).thenReturn(true);
    List<Decision> signals = new ArrayList<>();
    new MultiDayBreakouts(
            repository,
            settings,
            candles,
            instruments,
            exchange,
            new MarketHours(new MarketHoursSettings(Map.of())),
            new PositionSizer(),
            SignalSettings.defaults(),
            decisions,
            event -> {
              if (event instanceof SignalCreatedEvent s) {
                signals.add(s.decision());
              }
            },
            Clock.fixed(newest.closeTime().plusSeconds(3), ZoneOffset.UTC))
        .onCandleClosed(new CandleClosedEvent(newest, newest.closeTime()));
    assertThat(signals).hasSize(1);
    return signals.getFirst();
  }

  /** One hour of prices. */
  private static Candle candle(int hour, String high, String low, String close) {
    return new Candle(
        SYMBOL,
        Timeframe.H1,
        START.plus(Duration.ofHours(hour)),
        new BigDecimal("100"),
        new BigDecimal(high),
        new BigDecimal(low),
        new BigDecimal(close),
        BigDecimal.ONE);
  }

  /** The manager's state of a fresh trade. */
  private static TradeManagement plan(long trade) {
    return new TradeManagement(
        trade,
        Timeframe.H1,
        new BigDecimal("115.5"),
        null,
        new BigDecimal("20"),
        ExitPlan.MULTI_DAY,
        ManagementStage.INITIAL,
        new BigDecimal("85.5"),
        1,
        new BigDecimal("105.5"),
        0,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        0,
        START);
  }

  /** A trade waiting for its entry, with the rows it needs. */
  private long trade(long decision) {
    UUID user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@mday.example.com")
        .update();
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
                + " updated_at) VALUES (:c, :d, :u, 'MDAYUSD', 'LONG', 'WAITING_FOR_ENTRY', :cid,"
                + " 1, 0, 105.5, 85.5, 115.5, 1, now() + interval '1 hour', now(), now())"
                + " RETURNING id")
        .param("c", check)
        .param("d", decision)
        .param("u", user)
        .param("cid", "tp-mday-" + check)
        .query(Long.class)
        .single();
  }
}
