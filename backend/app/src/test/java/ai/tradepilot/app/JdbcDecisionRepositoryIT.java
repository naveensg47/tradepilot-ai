package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.CodeCandidate;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.FearGreed;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.domain.UpcomingEvent;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.decision.StrategyPlan;
import ai.tradepilot.signal.decision.TradeHorizon;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.style.SignalTypes;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V5 tables and the decision repository against a real database, including
 * the JSONB round trip and the one-decision-per-candle rule.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcDecisionRepositoryIT {

  private static final Instant OPEN = Instant.parse("2026-12-07T09:00:00Z");

  @Autowired private DecisionRepository repository;
  @Autowired private JdbcClient jdbc;
  @Autowired private SignalTypes signalTypes;
  @Autowired private StrategyBasisReader strategies;
  @Autowired private TradeManagementRepository managementPlans;

  @Test
  void storesAndReadsASignalWithItsPlan() {
    Decision saved = repository.save(signal("BTCUSD", OPEN));

    Decision loaded = repository.findById(saved.id()).orElseThrow();

    assertThat(loaded.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(loaded.regime()).isEqualTo(MarketRegime.TRENDING_UP);
    assertThat(loaded.indicators().adx14()).isEqualTo(30);
    assertThat(loaded.derivatives().fundingRatePct()).isEqualByComparingTo("0.01");
    assertThat(loaded.judgement().keyFactors()).containsExactly("ADX 30");
    assertThat(loaded.judgement().summary()).isEqualTo("Buying: a dip in a steady uptrend.");
    assertThat(loaded.aiCall().model()).isEqualTo("claude-opus-5-5");
    assertThat(loaded.signal().levels().stop()).isEqualByComparingTo("95400");
    assertThat(loaded.signal().size().contracts()).isEqualTo(83);
    assertThat(repository.exists("BTCUSD", Timeframe.H1, OPEN)).isTrue();
  }

  @Test
  void keepsEverythingTheAiWasShown() {
    Decision saved = repository.save(signal("BTCUSD", OPEN.minusSeconds(7200)));
    SetupRequest facts = facts(saved);

    repository.attachFacts(saved.id(), facts);

    assertThat(repository.findFacts(saved.id())).contains(facts);
  }

  @Test
  void factsThatCannotBeKeptNeverStopATrade() {
    Decision saved = repository.save(signal("BTCUSD", OPEN.minusSeconds(10800)));

    repository.attachFacts(-1, facts(saved));

    assertThat(repository.findFacts(-1)).isEmpty();
    assertThat(repository.findFacts(saved.id())).isEmpty();
  }

  /** What the AI could have been shown for a decision, with every part filled in. */
  private static SetupRequest facts(Decision decision) {
    Instant open = decision.candleOpenTime();
    return new SetupRequest(
        decision.symbol(),
        decision.timeframe(),
        open,
        new RegimeAssessment(MarketRegime.TRENDING_UP, "ADX 30", 4),
        decision.indicators(),
        decision.derivatives(),
        List.of(
            new Candle(
                decision.symbol(),
                decision.timeframe(),
                open,
                bd("95900"),
                bd("96100"),
                bd("95800"),
                bd("96000"),
                bd("12.5"))),
        new MarketNews(
            List.of(new NewsHeadline("Fed holds rates", "Reuters", null, open)),
            new FearGreed(30, "Fear", open),
            List.of(new UpcomingEvent("US CPI", open.plusSeconds(3600)))),
        new CodeCandidate(
            "SWING",
            Direction.LONG,
            SetupType.TREND_PULLBACK,
            "Dip in an uptrend",
            bd("96000"),
            bd("95400"),
            bd("96600"),
            bd("3.0")),
        "Higher lows on 1h",
        "Stop 300 to 900 points",
        "Order book: buyers 1.4x sellers near the price");
  }

  @Test
  void storesASkipAndFiltersByOutcome() {
    Instant open = OPEN.plusSeconds(3600);
    repository.save(
        new Decision(
            null,
            "XAUTUSD",
            Timeframe.H1,
            open,
            open.plusSeconds(3605),
            new BigDecimal("2650.5"),
            MarketRegime.CHAOTIC,
            "shock",
            null,
            null,
            DecisionOutcome.SKIPPED,
            SkipReason.REGIME_CHAOTIC,
            "Regime chaotic",
            null,
            null,
            null,
            null));

    List<Decision> skipped = repository.findRecent("XAUTUSD", DecisionOutcome.SKIPPED, 10);

    assertThat(skipped).extracting(Decision::skipReason).contains(SkipReason.REGIME_CHAOTIC);
  }

  @Test
  void findSinceReadsTheWholePeriodInSqlNewestFirstWithIdTieBreak() {
    // A quiet corner of time no other test writes to (R09).
    Instant base = Instant.parse("2025-03-10T00:00:00Z");
    repository.save(signal("BTCUSD", base.minus(java.time.Duration.ofDays(10))));
    Decision older = repository.save(signal("BTCUSD", base.minus(java.time.Duration.ofDays(2))));
    Decision tieA = repository.save(signal("BTCUSD", base.minus(java.time.Duration.ofDays(1))));
    Decision tieB = repository.save(signal("XAUTUSD", base.minus(java.time.Duration.ofDays(1))));
    Instant since = base.minus(java.time.Duration.ofDays(3));

    List<Decision> period =
        repository.findSince(DecisionOutcome.SIGNAL, since, 100).stream()
            .filter(d -> d.decidedAt().isBefore(base))
            .toList();

    assertThat(period).extracting(Decision::id).containsExactly(tieB.id(), tieA.id(), older.id());
    assertThat(
            repository.findSince(DecisionOutcome.SKIPPED, since, 100).stream()
                .filter(d -> d.decidedAt().isBefore(base)))
        .isEmpty();
  }

  @Test
  void findRecentKeepsToTheRange() {
    // Another quiet corner of time (ADR-0117).
    Instant day = Instant.parse("2025-05-10T18:30:00Z");
    Instant next = day.plus(java.time.Duration.ofDays(1));
    Decision inside = repository.save(signal("BTCUSD", day.plusSeconds(3600)));
    repository.save(signal("BTCUSD", day.minusSeconds(7200)));
    repository.save(signal("BTCUSD", next.plusSeconds(3600)));

    assertThat(repository.findRecent(null, null, new TimeRange(day, next), 100))
        .extracting(Decision::id)
        .containsExactly(inside.id());
    assertThat(repository.findRecent("BTCUSD", DecisionOutcome.SIGNAL, new TimeRange(day, null), 1))
        .hasSize(1);
  }

  @Test
  void readsLeaveOutTheCandlesOfAClosedMarket() {
    // Another quiet corner of time (ADR-0119, amendment 1).
    Instant day = Instant.parse("2025-07-05T00:00:00Z");
    Decision trade = repository.save(signal("BTCUSD", day));
    Decision chaotic = repository.save(skip(day.plusSeconds(3600), SkipReason.REGIME_CHAOTIC));
    Decision closed = repository.save(skip(day.plusSeconds(7200), SkipReason.MARKET_CLOSED));
    var range = new TimeRange(day, day.plus(java.time.Duration.ofDays(1)));

    assertThat(repository.findRecentReads(null, null, range, 2))
        .extracting(Decision::id)
        .containsExactly(chaotic.id(), trade.id());
    assertThat(repository.findRecent(null, null, range, 1))
        .extracting(Decision::id)
        .containsExactly(closed.id());
  }

  /** A skipped Bitcoin candle. */
  private static Decision skip(Instant open, SkipReason reason) {
    return new Decision(
        null,
        "BTCUSD",
        Timeframe.H1,
        open,
        open.plusSeconds(3605),
        new BigDecimal("96000"),
        null,
        null,
        null,
        null,
        DecisionOutcome.SKIPPED,
        reason,
        "test",
        null,
        null,
        null,
        null);
  }

  @Test
  void oneDecisionPerCandle() {
    Instant open = OPEN.plusSeconds(7200);
    repository.save(signal("BTCUSD", open));

    assertThatThrownBy(() -> repository.save(signal("BTCUSD", open)))
        .isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void storesTheAdoptedStrategyASignalCameFrom() {
    UUID user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@example.com")
        .update();
    long adoptedId =
        jdbc.sql(
                "INSERT INTO adopted_strategy (user_id, symbol, style, candidate_id, strategy,"
                    + " adopted_at) VALUES (:user, 'BTCUSD', 'INTRADAY', 'c1', '{}'::jsonb, now())"
                    + " RETURNING id")
            .param("user", user)
            .query(Long.class)
            .single();
    StrategyPlan plan = new StrategyPlan(adoptedId, "c1", new BigDecimal("1.0"), 24);

    Decision saved = repository.save(signal("BTCUSD", OPEN.plusSeconds(4 * 3600), plan));

    assertThat(repository.findById(saved.id()).orElseThrow().signal().strategy()).isEqualTo(plan);
    assertThat(
            repository.findById(
                repository.save(signal("XAUTUSD", OPEN.plusSeconds(5 * 3600), null)).id()))
        .hasValueSatisfying(d -> assertThat(d.signal().strategy()).isNull());
  }

  /**
   * Trade types (ADR-0114, V66): the AI's pick is stored with the signal, read back, shown on the
   * Trades page and used by the trade manager (its chart and ATR); a signal without one is shown
   * with the type of its candle size.
   */
  @Test
  void storesTheTradeTypeAndTheTradeManagerUsesItsChart() {
    TradeHorizon intraday =
        new TradeHorizon(TradingStyle.INTRADAY, Timeframe.M15, new BigDecimal("250.5"));
    Decision typed = signal("BTCUSD", OPEN.plusSeconds(8 * 3600), null);
    typed = withSignal(typed, typed.signal().withHorizon(intraday));
    Decision saved = repository.save(typed);
    Decision plain = repository.save(signal("XAUTUSD", OPEN.plusSeconds(9 * 3600), null));

    assertThat(repository.findById(saved.id()).orElseThrow().signal().horizon())
        .isEqualTo(intraday);
    assertThat(repository.findById(plain.id()).orElseThrow().signal().horizon()).isNull();

    var types = signalTypes.byDecision(List.of(saved.id(), plain.id()));
    assertThat(types.get(saved.id()).style()).isEqualTo(TradingStyle.INTRADAY);
    assertThat(types.get(saved.id()).inferred()).isFalse();
    assertThat(types.get(saved.id()).target3()).isEqualByComparingTo("97800");
    assertThat(types.get(plain.id()).style())
        .as("an older 1h signal reads as a swing")
        .isEqualTo(TradingStyle.SWING);
    assertThat(types.get(plain.id()).inferred()).isTrue();

    assertThat(managementPlans.seed(saved.id()))
        .hasValueSatisfying(seed -> {
          assertThat(seed.timeframe()).isEqualTo(Timeframe.M15);
          assertThat(seed.atr()).isEqualByComparingTo("250.5");
        });
    assertThat(managementPlans.seed(plain.id()))
        .hasValueSatisfying(seed -> assertThat(seed.timeframe()).isEqualTo(Timeframe.H1));
  }

  /**
   * The strategy behind a trade (ADR-0129) is worked out from what was stored: the setup, a waiting
   * plan that fired, or the adopted strategy's own kind.
   */
  @Test
  void namesTheStrategyBehindEachSignal() {
    UUID user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@example.com")
        .update();
    long adoptedId =
        jdbc.sql(
                "INSERT INTO adopted_strategy (user_id, symbol, style, candidate_id, strategy,"
                    + " adopted_at) VALUES (:user, 'BTCUSD', 'INTRADAY', 'c2',"
                    + " '{\"family\":\"EMA_CROSS\"}'::jsonb, now()) RETURNING id")
            .param("user", user)
            .query(Long.class)
            .single();
    Decision read = repository.save(signal("BTCUSD", OPEN.plusSeconds(20 * 3600), null));
    Decision fired = repository.save(signal("BTCUSD", OPEN.plusSeconds(21 * 3600), null));
    Decision adopted =
        repository.save(
            signal(
                "BTCUSD",
                OPEN.plusSeconds(22 * 3600),
                new StrategyPlan(adoptedId, "c2", BigDecimal.ZERO, 24)));
    jdbc.sql(
            """
            INSERT INTO ready_trade (symbol, source_decision_id, direction, setup_type, conviction,
              trigger_price, stop_price, target1_price, target2_price, target3_price, atr,
              price_at_arming, reason, created_at, expires_at, status, closed_at,
              fired_decision_id)
            VALUES ('BTCUSD', :source, 'LONG', 'TREND_PULLBACK', 4, 100, 90, 110, 0, 0, 5, 101,
              'Buy the dip.', now(), now() + interval '1 hour', 'FIRED', now(), :fired)
            """)
        .param("source", read.id())
        .param("fired", fired.id())
        .update();

    var bases = strategies.byDecision(List.of(read.id(), fired.id(), adopted.id(), -1L));

    assertThat(bases).containsOnlyKeys(read.id(), fired.id(), adopted.id());
    assertThat(bases.get(read.id()).origin()).isEqualTo(StrategyBasis.Origin.AI_READ);
    assertThat(bases.get(read.id()).code()).isEqualTo(read.signal().setupType().name());
    assertThat(bases.get(read.id()).reason()).isNotBlank();
    assertThat(bases.get(fired.id()).origin()).isEqualTo(StrategyBasis.Origin.AI_PLAN);
    assertThat(bases.get(adopted.id()).line())
        .isEqualTo("Canyon Husky · Trend turn (Your adopted strategy)");
  }

  /** The same decision with another signal. */
  private static Decision withSignal(Decision d, TradeSignal signal) {
    return new Decision(
        d.id(),
        d.symbol(),
        d.timeframe(),
        d.candleOpenTime(),
        d.decidedAt(),
        d.closePrice(),
        d.regime(),
        d.regimeReason(),
        d.indicators(),
        d.derivatives(),
        d.outcome(),
        d.skipReason(),
        d.skipDetail(),
        d.judgement(),
        d.aiCall(),
        d.promptVersion(),
        signal,
        d.bigPicture(),
        d.priceAction());
  }

  /**
   * Decisions stored before the pivot and support/resistance fields existed have no value for them;
   * reading such a row must give 0 ("none") instead of failing the Insights page.
   */
  @Test
  void readsADecisionStoredBeforeThePivotFieldsExisted() {
    Decision saved = repository.save(signal("BTCUSD", OPEN.plusSeconds(6 * 3600)));
    jdbc.sql(
            "UPDATE analysis_run SET indicators = indicators - 'pivotLow' - 'pivotHigh'"
                + " - 'resistance' - 'support' WHERE id = :id")
        .param("id", saved.id())
        .update();

    Decision loaded = repository.findById(saved.id()).orElseThrow();

    assertThat(loaded.indicators().pivotLow()).isZero();
    assertThat(loaded.indicators().pivotHigh()).isZero();
    assertThat(loaded.indicators().adx14()).isEqualTo(30);
  }

  private static Decision signal(String symbol, Instant open) {
    return signal(symbol, open, null);
  }

  private static Decision signal(String symbol, Instant open, StrategyPlan strategy) {
    IndicatorSnapshot indicators =
        new IndicatorSnapshot(
            96000, 95800, 95000, 90000, 0.4, 58, 120, 100, 20, 30, 28, 14, 400, 0.42, 55, 2.1, 40,
            0.7, 1.3, 98000, 95500, 1.1, 0.1, 95500, 98000, 98000, 95500);
    TradeSignal plan =
        new TradeSignal(
            Direction.LONG,
            SetupType.TREND_PULLBACK,
            4,
            new TradeLevels(
                bd("96000"),
                bd("95400"),
                bd("96600"),
                bd("97200"),
                bd("97800"),
                bd("600"),
                bd("3.0"),
                bd("98000")),
            new PositionSize(83, bd("49.80"), bd("7968.00"), bd("0.80"), false),
            bd("10000"),
            SignalTracking.created(),
            null);
    if (strategy != null) {
      plan = plan.withStrategy(strategy);
    }
    return new Decision(
        null,
        symbol,
        Timeframe.H1,
        open,
        open.plusSeconds(3605),
        bd("96000"),
        MarketRegime.TRENDING_UP,
        "ADX 30",
        indicators,
        new DerivativesStats(symbol, bd("0.01"), bd("1000"), null, null, null, null),
        DecisionOutcome.SIGNAL,
        null,
        null,
        new SetupJudgement(
            true,
            Direction.LONG,
            SetupType.TREND_PULLBACK,
            4,
            "Below EMA 50",
            "Pullback in an uptrend.",
            List.of("ADX 30"),
            "Buying: a dip in a steady uptrend."),
        new AiCallInfo("claude-opus-5-5", 1500, 400, 3000),
        "setup-judge-v1",
        plan);
  }

  private static BigDecimal bd(String value) {
    return new BigDecimal(value);
  }
}
