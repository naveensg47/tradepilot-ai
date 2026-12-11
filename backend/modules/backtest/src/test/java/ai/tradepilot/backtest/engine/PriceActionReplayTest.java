package ai.tradepilot.backtest.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.regime.RegimeSettings;
import ai.tradepilot.backtest.BacktestSource;
import ai.tradepilot.backtest.strategy.StrategyConfig;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.execution.manager.TradeManagerSettings;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.candidate.SetupDetector;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Replays a hand-made gold day shaped like 10-11 December 2026 on 15 minute candles (ADR-0035): a
 * quiet warm-up near 3,770, a stepwise fall of about 150 points to 3,630 with lower highs and small
 * pullbacks, a short base, then a stepwise rally of about 75 points. The indicator setups alone
 * (ADR-0029) take nothing here; with the price action reader the replay must take trades both ways
 * and catch the gold scalp target (10 points) several times. This is a shape check of the rules on
 * a known story, not a performance claim: real candles are replayed on the trader's machine
 * (docs/learning/price-action.md).
 */
class PriceActionReplayTest {

  private static final Instrument GOLD =
      new Instrument(
          1L, "XAUTUSD", "perpetual_futures", new BigDecimal("0.01"), new BigDecimal("0.01"), true);
  private static final Timeframe M15 = Timeframe.M15;
  private static final Instant START = Instant.parse("2026-12-06T00:00:00Z");
  private static final int WARM_UP = 380;
  private static final FeeModel FEES =
      new FeeModel(new BigDecimal("0.02"), new BigDecimal("0.05"), new BigDecimal("18"), 1);

  @Test
  void priceActionTradesTheFallAndTheRally() {
    List<Candle> day = goldDay();

    BacktestResult indicatorsOnly = run(engine(false), day);
    BacktestResult priceAction = run(engine(true), day);

    print("indicators only", indicatorsOnly);
    print("price action", priceAction);
    assertThat(priceAction.trades().size()).isGreaterThan(indicatorsOnly.trades().size());
    assertThat(priceAction.trades())
        .anyMatch(t -> t.direction() == Direction.SHORT)
        .anyMatch(t -> t.direction() == Direction.LONG);
    long reachedTarget = priceAction.trades().stream().filter(t -> t.target1At() != null).count();
    assertThat(reachedTarget).isGreaterThanOrEqualTo(3);
    assertThat(priceAction.metrics().netPnl()).isPositive();
  }

  /** The engine, with or without the price action reader. */
  private static BacktestEngine engine(boolean priceAction) {
    IndicatorCalculator indicators = new IndicatorCalculator(IndicatorSettings.defaults());
    RegimeClassifier regimes = new RegimeClassifier(RegimeSettings.defaults());
    return priceAction
        ? BacktestEngine.withPriceAction(
            indicators,
            regimes,
            new PositionSizer(),
            new SetupDetector(),
            new PriceActionReader(),
            600)
        : new BacktestEngine(indicators, regimes, new PositionSizer(), new SetupDetector());
  }

  /** Replays the scenario with the Scalp rules and the 10-point gold target. */
  private static BacktestResult run(BacktestEngine engine, List<Candle> all) {
    StyleProfile scalp = TradingStyleSettings.defaultSettings().profile(TradingStyle.SCALP);
    Instant from = all.get(WARM_UP).openTime();
    Instant to = all.getLast().openTime().plus(M15.duration());
    List<Candle> replay = all.stream().filter(c -> !c.openTime().isBefore(from)).toList();
    return engine.run(
        new BacktestInput(
            GOLD,
            M15,
            all,
            replay,
            from,
            to,
            new BigDecimal("10000"),
            StrategyConfig.of(
                "test-prompt",
                SignalSettings.defaults().withStyle(scalp),
                TradeManagerSettings.defaults(),
                DisciplineSettings.defaults(),
                "SCALP",
                scalp.targetPointsOf("XAUTUSD")),
            BacktestSource.CODE_RULES,
            Map.of(),
            List.of(),
            FEES,
            ZoneId.of("Asia/Kolkata"),
            null));
  }

  /** Logs the trades, so a failing run shows what happened. */
  private static void print(String label, BacktestResult result) {
    System.out.printf(
        "%s: %d idea(s), %d trade(s), net %s, skipped %s%n",
        label, result.ideas(), result.trades().size(), result.metrics().netPnl(), result.skipped());
    result
        .trades()
        .forEach(t ->
            System.out.printf(
                "  %s %s entry %s stop %s t1 %s exit %s %s%n",
                t.openedAt(),
                t.direction(),
                t.entry(),
                t.stop(),
                t.target1(),
                t.exitPrice(),
                t.exitReason()));
  }

  /** The scenario: warm-up, fall, base, rally. */
  private static List<Candle> goldDay() {
    Path path = new Path(new Random(7));
    for (int i = 0; i < WARM_UP; i++) {
      path.drift(3770 + 6 * Math.sin(i / 6.0), 4);
    }
    // Fall: legs of four candles down, two candles back up (lower highs), about 150 points.
    for (int leg = 0; leg < 9; leg++) {
      for (int k = 0; k < 4; k++) {
        path.move(-6.5, 3);
      }
      for (int k = 0; k < 2; k++) {
        path.move(+4.5, 2.5);
      }
    }
    path.move(-7, 3);
    // Base near the low.
    for (int i = 0; i < 12; i++) {
      path.drift(path.price + (i % 2 == 0 ? 2 : -2), 3);
    }
    // Rally: legs of four candles up, two candles back (higher lows), about 75 points.
    for (int leg = 0; leg < 5; leg++) {
      for (int k = 0; k < 4; k++) {
        path.move(+6, 3);
      }
      for (int k = 0; k < 2; k++) {
        path.move(-4, 2.5);
      }
    }
    for (int i = 0; i < 12; i++) {
      path.drift(path.price + (i % 2 == 0 ? 1.5 : -1.5), 3);
    }
    return path.candles;
  }

  /** Writes 15 minute candles that follow a price path, with seeded wicks. */
  private static final class Path {
    private final Random random;
    private final List<Candle> candles = new ArrayList<>();
    private double price = 3770;

    /**
     * @param random seeded noise
     */
    Path(Random random) {
      this.random = random;
    }

    /** One candle moving by {@code change} with wicks up to {@code wick} points. */
    void move(double change, double wick) {
      double open = price;
      double close = price + change + (random.nextDouble() - 0.5);
      add(open, close, wick);
    }

    /** One candle closing near {@code target}. */
    void drift(double target, double wick) {
      add(price, target + (random.nextDouble() - 0.5) * 2, wick);
    }

    /** Adds a candle and moves the price to its close. */
    private void add(double open, double close, double wick) {
      double high = Math.max(open, close) + random.nextDouble() * wick;
      double low = Math.min(open, close) - random.nextDouble() * wick;
      candles.add(
          new Candle(
              "XAUTUSD",
              M15,
              START.plus(Duration.ofMinutes(15L * candles.size())),
              bd(open),
              bd(high),
              bd(low),
              bd(close),
              BigDecimal.valueOf(100)));
      price = close;
    }
  }

  /** Two-decimal price. */
  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
  }
}
