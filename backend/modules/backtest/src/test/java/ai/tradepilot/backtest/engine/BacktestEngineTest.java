package ai.tradepilot.backtest.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.regime.RegimeSettings;
import ai.tradepilot.backtest.BacktestSource;
import ai.tradepilot.backtest.strategy.StrategyConfig;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.manager.TradeManagerSettings;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.candidate.SetupDetector;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Drives the engine with hand-made candles: a steady uptrend for the indicator warm-up, then a
 * scenario after one recorded long idea at the last warm-up close. The levels the engine chose are
 * read from a first run, so each scenario can aim at the stop or a target exactly.
 */
class BacktestEngineTest {

  private static final Instrument BTC =
      new Instrument(
          27L, "BTCUSD", "perpetual_futures", new BigDecimal("0.5"), new BigDecimal("0.001"), true);
  private static final Timeframe M15 = Timeframe.M15;
  private static final Instant START = Instant.parse("2026-11-01T00:00:00Z");
  private static final int WARM_UP = 400;
  private static final FeeModel FEES =
      new FeeModel(new BigDecimal("0.02"), new BigDecimal("0.05"), new BigDecimal("18"), 1);

  private BacktestEngine engine;
  private List<Candle> warmUp;
  private Instant ideaCandle;
  private BigDecimal entry;

  @BeforeEach
  void setUp() {
    engine =
        new BacktestEngine(
            new IndicatorCalculator(IndicatorSettings.defaults()),
            new RegimeClassifier(RegimeSettings.defaults()),
            new PositionSizer(),
            new SetupDetector());
    warmUp = rising(WARM_UP);
    ideaCandle = warmUp.getLast().openTime();
    entry = warmUp.getLast().close();
  }

  @Test
  void aCandleBelowTheStopEndsTheTradeAtTheStopWithSlippageAndFees() {
    BacktestTrade plan = plan();
    BacktestResult result =
        recorded(fillCandle(), bar(plan.stop().subtract(BigDecimal.valueOf(50)), entry));

    BacktestTrade t = result.trades().getFirst();
    assertThat(t.exitReason()).isEqualTo(BacktestExitReason.STOP_LOSS);
    assertThat(t.exitPrice()).isEqualByComparingTo(plan.stop().subtract(new BigDecimal("0.5")));
    assertThat(t.fees()).isPositive();
    assertThat(t.pnl()).isLessThan(t.riskAmount().negate());
    assertThat(t.rMultiple()).isLessThan(new BigDecimal("-1"));
    assertThat(result.metrics().endingEquity())
        .isEqualByComparingTo(new BigDecimal("10000").add(t.pnl()));
  }

  @Test
  void whenOneCandleTouchesTheStopAndTargetOneTheStopWins() {
    BacktestTrade plan = plan();
    BacktestResult result =
        recorded(
            fillCandle(),
            bar(plan.stop().subtract(BigDecimal.ONE), plan.target1().add(BigDecimal.ONE)));

    assertThat(result.trades().getFirst().exitReason()).isEqualTo(BacktestExitReason.STOP_LOSS);
    assertThat(result.trades().getFirst().target1At()).isNull();
  }

  @Test
  void targetOneSellsHalfAndMovesTheStopToBreakEven() {
    BacktestTrade plan = plan();
    BigDecimal t1 = plan.target1();
    BacktestResult result =
        recorded(
            fillCandle(),
            bar(entry.add(BigDecimal.TEN), t1.add(BigDecimal.ONE), t1),
            bar(entry.subtract(BigDecimal.valueOf(5)), t1));

    BacktestTrade t = result.trades().getFirst();
    assertThat(t.target1At()).isNotNull();
    assertThat(t.exitReason()).isEqualTo(BacktestExitReason.BREAK_EVEN);
    // Half at target 1, half at entry + 0.1%: the average is between them and the trade won.
    assertThat(t.exitPrice()).isGreaterThan(entry).isLessThan(t1);
    assertThat(t.pnl()).isPositive();
  }

  @Test
  void theTakeProfitClosesEverythingAtTargetThree() {
    BacktestTrade plan = plan();
    BigDecimal tp = plan.takeProfit();
    BacktestResult result =
        recorded(fillCandle(), bar(entry.add(BigDecimal.ONE), tp.add(BigDecimal.ONE), tp));

    BacktestTrade t = result.trades().getFirst();
    assertThat(t.exitReason()).isEqualTo(BacktestExitReason.TAKE_PROFIT);
    // 3R before fees; fees on a tight 15-minute stop cost a large part of 1R.
    assertThat(t.rMultiple()).isGreaterThan(new BigDecimal("2"));
  }

  @Test
  void targetOneThatNeverComesEndsInATimeStop() {
    List<Candle> scenario = new ArrayList<>();
    scenario.add(fillCandle());
    for (int i = 0; i < TradeManagerSettings.defaults().timeStopBars() + 2; i++) {
      scenario.add(bar(entry.subtract(BigDecimal.TWO), entry.add(BigDecimal.TWO)));
    }
    BacktestResult result = recorded(scenario.toArray(Candle[]::new));

    assertThat(result.trades().getFirst().exitReason()).isEqualTo(BacktestExitReason.TIME_STOP);
  }

  @Test
  void anEntryThePriceNeverComesBackToIsNotFilled() {
    // The next candle gaps 100 points above the entry and never comes back.
    BigDecimal up = entry.add(BigDecimal.valueOf(100));
    BigDecimal top = up.add(BigDecimal.TEN);
    List<Candle> all = new ArrayList<>(warmUp);
    all.add(new Candle("BTCUSD", M15, openAt(1), up, top, up, up, BigDecimal.TEN));
    all.add(new Candle("BTCUSD", M15, openAt(2), up, top, up, up, BigDecimal.TEN));

    BacktestResult result =
        run(all, Map.of(ideaCandle, Direction.LONG), BacktestSource.RECORDED_AI);

    assertThat(result.trades()).isEmpty();
    assertThat(result.notFilled()).isEqualTo(1);
    assertThat(result.ideas()).isEqualTo(1);
  }

  @Test
  void twoLossesInARowStartABreakThatSkipsTheNextIdea() {
    BigDecimal crash = entry.subtract(BigDecimal.valueOf(1000));
    List<Candle> scenario = new ArrayList<>(warmUp);
    // Loss 1: fill, stop. Back to the entry. Loss 2: fill, stop. Back again; a third idea.
    scenario.add(fillCandleAt(1));
    scenario.add(barAt(2, crash, entry));
    scenario.add(barAt(3, entry, entry.add(BigDecimal.ONE), entry));
    scenario.add(fillCandleAt(4));
    scenario.add(barAt(5, crash, entry));
    scenario.add(barAt(6, entry, entry.add(BigDecimal.ONE), entry));
    scenario.add(fillCandleAt(7));
    Map<Instant, Direction> ideas =
        Map.of(ideaCandle, Direction.LONG, openAt(3), Direction.LONG, openAt(6), Direction.LONG);

    BacktestResult result = run(scenario, ideas, BacktestSource.RECORDED_AI);

    assertThat(result.trades()).hasSize(2);
    assertThat(result.skipped()).containsEntry("COOLDOWN", 1);
    assertThat(result.metrics().longestLosingStreak()).isEqualTo(2);
  }

  @Test
  void codeRulesTradePullbacksInARisingMarket() {
    List<Candle> all = new ArrayList<>(warmUp);
    all.addAll(wavyRise(WARM_UP + 200).subList(WARM_UP, WARM_UP + 200));

    BacktestResult result = run(all, Map.of(), BacktestSource.CODE_RULES);

    assertThat(result.ideas()).isPositive();
    assertThat(result.trades()).isNotEmpty();
    assertThat(result.trades()).allMatch(t -> t.direction() == Direction.LONG);
    assertThat(result.metrics().fees()).isPositive();
    assertThat(result.equityCurve()).hasSize(result.trades().size() + 1);
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Learns the engine's levels: the idea, a fill, and the end of the test. */
  private BacktestTrade plan() {
    BacktestResult result = recorded(fillCandle());
    assertThat(result.trades()).hasSize(1);
    assertThat(result.trades().getFirst().exitReason()).isEqualTo(BacktestExitReason.END_OF_TEST);
    return result.trades().getFirst();
  }

  /**
   * Runs the warm-up plus a scenario with one recorded long idea at the last warm-up candle. Each
   * scenario candle opens at the previous close, as exchange candles do.
   */
  private BacktestResult recorded(Candle... scenario) {
    List<Candle> all = new ArrayList<>(warmUp);
    for (int i = 0; i < scenario.length; i++) {
      Candle c = scenario[i];
      BigDecimal open = all.getLast().close();
      all.add(
          new Candle(
              c.symbol(),
              M15,
              openAt(i + 1),
              open,
              c.high().max(open),
              c.low().min(open),
              c.close(),
              c.volume()));
    }
    return run(all, Map.of(ideaCandle, Direction.LONG), BacktestSource.RECORDED_AI);
  }

  /** Runs the engine from the last warm-up close to the end of the candles. */
  private BacktestResult run(
      List<Candle> all, Map<Instant, Direction> ideas, BacktestSource source) {
    Instant from = ideaCandle.plus(M15.duration());
    Instant to = all.getLast().openTime().plus(M15.duration());
    List<Candle> replay = all.stream().filter(c -> !c.openTime().isBefore(from)).toList();
    return engine.run(
        new BacktestInput(
            BTC,
            M15,
            all,
            replay,
            from,
            to,
            new BigDecimal("10000"),
            StrategyConfig.of(
                "test-prompt",
                SignalSettings.defaults(),
                TradeManagerSettings.defaults(),
                DisciplineSettings.defaults(),
                "INTRADAY",
                null),
            source,
            ideas,
            List.of(),
            FEES,
            ZoneId.of("Asia/Kolkata"),
            null));
  }

  /** The candle after the idea: trades through the entry and stays near it. */
  private Candle fillCandle() {
    return bar(entry.subtract(BigDecimal.TWO), entry.add(BigDecimal.TWO), entry);
  }

  /** A fill candle at {@code n} candles after the idea. */
  private Candle fillCandleAt(int n) {
    return barAt(n, entry.subtract(BigDecimal.TWO), entry.add(BigDecimal.TWO), entry);
  }

  /** A candle opening at the entry with the given low and high, closing at the entry. */
  private Candle bar(BigDecimal low, BigDecimal high) {
    return bar(low, high, entry);
  }

  /** A candle opening at the entry; time is set when the scenario is assembled. */
  private Candle bar(BigDecimal low, BigDecimal high, BigDecimal close) {
    return barAt(0, low, high, close);
  }

  /** A candle {@code n} candles after the idea candle, opening at the entry. */
  private Candle barAt(int n, BigDecimal low, BigDecimal high) {
    return barAt(n, low, high, entry);
  }

  /** A candle {@code n} candles after the idea candle. */
  private Candle barAt(int n, BigDecimal low, BigDecimal high, BigDecimal close) {
    BigDecimal open = entry;
    BigDecimal hi = high.max(open).max(close);
    BigDecimal lo = low.min(open).min(close);
    return new Candle("BTCUSD", M15, openAt(n), open, hi, lo, close, BigDecimal.TEN);
  }

  /** Open time of the candle {@code n} candles after the idea candle. */
  private Instant openAt(int n) {
    return ideaCandle.plus(M15.duration().multipliedBy(n));
  }

  /** Candles rising about 25 points per 15 minutes from 90,000. */
  private static List<Candle> rising(int count) {
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      double close = 90_000 + 25.0 * i + 5 * Math.sin(i);
      double open = i == 0 ? close : list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              "BTCUSD",
              M15,
              START.plus(Duration.ofMinutes(15L * i)),
              bd(open),
              bd(Math.max(open, close) + 7.5),
              bd(Math.min(open, close) - 7.5),
              bd(close),
              BigDecimal.TEN));
    }
    return list;
  }

  /**
   * A rise with regular dips back to the 20-candle average, so the setup detector sees pullbacks
   * (ADR-0029). It starts where {@link #rising} ends its warm-up, so the two join smoothly.
   */
  private static List<Candle> wavyRise(int count) {
    List<Candle> list = new ArrayList<>(rising(WARM_UP));
    for (int i = WARM_UP; i < count; i++) {
      double close = 90_000 + 25.0 * i + 5 * Math.sin(i) + 250 * Math.sin((i - WARM_UP) / 3.0);
      double open = list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              "BTCUSD",
              M15,
              START.plus(Duration.ofMinutes(15L * i)),
              bd(open),
              bd(Math.max(open, close) + 7.5),
              bd(Math.min(open, close) - 40),
              bd(close),
              BigDecimal.TEN));
    }
    return list;
  }

  /** Rounds to the 0.5 tick. */
  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(Math.round(value * 2) / 2.0);
  }
}
