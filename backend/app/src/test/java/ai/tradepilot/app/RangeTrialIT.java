package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.manager.ExitPlan;
import ai.tradepilot.execution.manager.ManagementStage;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.signal.adopted.StrategyTrades;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.multiday.MultiDayRepository;
import ai.tradepilot.signal.rangetrial.RangeTrialRepository;
import ai.tradepilot.signal.rangetrial.RangeTrialRepository.Results;
import ai.tradepilot.signal.rangetrial.RangeTrialRepository.Switch;
import ai.tradepilot.signal.rangetrial.RangeTrialSettings;
import ai.tradepilot.signal.reentry.StopOuts;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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
 * Integration test: Flyway V78 and the sideways trial (ADR-0146): its switch, its results and how
 * its trades are managed and named. Rolls back after each test.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
@Transactional
class RangeTrialIT {

  private static final String SYMBOL = "RTRIALUSD";
  private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");

  @Autowired private RangeTrialRepository repository;
  @Autowired private RangeTrialSettings configured;
  @Autowired private TradeManagementRepository plans;
  @Autowired private StrategyBasisReader strategies;
  @Autowired private StopOuts stopOuts;
  @Autowired private StrategyTrades strategyTrades;
  @Autowired private MultiDayRepository multiDay;
  @Autowired private JdbcClient jdbc;

  @Test
  void theConfiguredTrialIsSmallAndParksItself() {
    assertThat(configured.symbols()).containsExactly("BTCUSD", "XAUTUSD");
    assertThat(configured.maxOpen()).isEqualTo(1);
    assertThat(configured.parkAtR()).isEqualByComparingTo("3");
    assertThat(configured.reviewAfter()).isEqualTo(10);
  }

  @Test
  void keepsTheSwitchAndWhyItIsOff() {
    assertThat(repository.findSwitch()).isEmpty();
    repository.save(new Switch(true, false, START));
    repository.save(new Switch(false, true, START.plusSeconds(60)));
    assertThat(repository.findSwitch()).contains(new Switch(false, true, START.plusSeconds(60)));
  }

  @Test
  void aTradeIsNamedAndClosesAfterADayAtTheLatest() {
    long decision = signal(SetupType.RANGE_TRIAL);

    assertThat(strategies.byDecision(List.of(decision)).get(decision).line())
        .isEqualTo("Sideways trial (Fixed rule, not the AI)");
    assertThat(plans.seed(decision).orElseThrow().fixedRulePlan()).isEqualTo(ExitPlan.RANGE_TRIAL);
    long trade = trade(decision, user());
    plans.save(plan(trade));
    assertThat(plans.find(trade).orElseThrow().plan()).isEqualTo(ExitPlan.RANGE_TRIAL);
  }

  @Test
  void countsItsOwnClosedTestnetTradesOnly() {
    UUID user = user();
    close(trade(signal(SetupType.RANGE_TRIAL), user), "1.5", "2", START.plus(Duration.ofDays(1)));
    close(trade(signal(SetupType.RANGE_TRIAL), user), "-2", "2", START.plus(Duration.ofDays(2)));
    close(trade(signal(SetupType.BREAKOUT), user), "-50", "10", START.plus(Duration.ofDays(2)));

    Results all = repository.resultsSince(Instant.EPOCH);
    assertThat(all.closed()).isEqualTo(2);
    assertThat(all.won()).isEqualTo(1);
    assertThat(all.money()).isEqualByComparingTo("-0.5");
    assertThat(all.r()).isEqualByComparingTo("-0.25");
    Results later = repository.resultsSince(START.plus(Duration.ofHours(36)));
    assertThat(later.closed()).isEqualTo(1);
    assertThat(later.r()).isEqualByComparingTo("-1");
    assertThat(repository.lastClosed(SYMBOL)).contains(START.plus(Duration.ofDays(2)));
    assertThat(repository.open()).isZero();
    // Only the ordinary trade may get a quick second try after its stop.
    assertThat(stopOuts.since(SYMBOL, START)).hasSize(1);

    trade(signal(SetupType.RANGE_TRIAL), user);
    assertThat(repository.open()).isEqualTo(1);
    assertThat(repository.marketTaken(SYMBOL)).isTrue();
    // It makes room for a strategy or a multi-day trade (ADR-0173), any other trade does not.
    assertThat(strategyTrades.marketTaken(SYMBOL)).isFalse();
    assertThat(multiDay.marketTaken(SYMBOL)).isFalse();
  }

  @Test
  void anOrdinaryTradeHoldsItsMarket() {
    trade(signal(SetupType.BREAKOUT), user());

    assertThat(strategyTrades.marketTaken(SYMBOL)).isTrue();
    assertThat(multiDay.marketTaken(SYMBOL)).isTrue();
  }

  /** An account of its own. */
  private UUID user() {
    UUID user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@rtrial.example.com")
        .update();
    return user;
  }

  /** A stored decision with its signal. */
  private long signal(SetupType setup) {
    int minutes = 15 * jdbc.sql("SELECT count(*) FROM analysis_run").query(Integer.class).single();
    long decision =
        jdbc.sql(
                "INSERT INTO analysis_run (symbol, timeframe, candle_open_time, decided_at,"
                    + " close_price, outcome) VALUES (:s, '15m', :at, now(), 100, 'SIGNAL')"
                    + " RETURNING id")
            .param("s", SYMBOL)
            .param("at", START.plus(Duration.ofMinutes(minutes)).atOffset(ZoneOffset.UTC))
            .query(Long.class)
            .single();
    jdbc.sql(
            "INSERT INTO signal (analysis_run_id, symbol, timeframe, direction, setup_type,"
                + " conviction, entry_price, stop_price, target1_price, target2_price,"
                + " target3_price, risk_per_unit, reward_to_risk, size_contracts, risk_amount,"
                + " notional, leverage, capped_by_leverage, reference_equity, status, created_at)"
                + " VALUES (:d, :s, '15m', 'LONG', :setup, 3, 100, 90, 110, 110, 110, 10, 1, 1, 1,"
                + " 1, 1, false, 100, 'NEW', now())")
        .param("d", decision)
        .param("s", SYMBOL)
        .param("setup", setup.name())
        .update();
    return decision;
  }

  /** A trade waiting for its entry. */
  private long trade(long decision, UUID user) {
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
                + " updated_at) VALUES (:c, :d, :u, :s, 'LONG', 'WAITING_FOR_ENTRY', :cid, 1, 0,"
                + " 100, 90, 110, 1, now() + interval '1 hour', now(), now()) RETURNING id")
        .param("c", check)
        .param("d", decision)
        .param("u", user)
        .param("s", SYMBOL)
        .param("cid", "tp-rt-" + check)
        .query(Long.class)
        .single();
  }

  /** Ends a trade at its stop with a result. */
  private void close(long trade, String pnl, String risk, Instant at) {
    jdbc.sql(
            "UPDATE trade SET status = 'CLOSED', exit_reason = 'STOP_LOSS', pnl = :pnl,"
                + " risk_amount = :risk, closed_at = :at WHERE id = :id")
        .param("pnl", new BigDecimal(pnl))
        .param("risk", new BigDecimal(risk))
        .param("at", at.atOffset(ZoneOffset.UTC))
        .param("id", trade)
        .update();
  }

  /** The manager's state of a fresh trade. */
  private static TradeManagement plan(long trade) {
    return new TradeManagement(
        trade,
        Timeframe.M15,
        new BigDecimal("110"),
        null,
        new BigDecimal("10"),
        ExitPlan.RANGE_TRIAL,
        ManagementStage.INITIAL,
        new BigDecimal("90"),
        1,
        new BigDecimal("100"),
        0,
        null,
        null,
        START.plus(Duration.ofHours(24)),
        null,
        null,
        null,
        null,
        0,
        START);
  }
}
