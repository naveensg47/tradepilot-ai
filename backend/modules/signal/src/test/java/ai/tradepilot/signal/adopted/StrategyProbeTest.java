package ai.tradepilot.signal.adopted;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyInForce;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests the search for the price at which a strategy signals, with the real breakout rule. */
class StrategyProbeTest {

  private static final Instant START = Instant.parse("2026-09-01T00:00:00Z");
  private static final BigDecimal TICK = new BigDecimal("0.5");

  private final RegimeClassifier regimes = mock(RegimeClassifier.class);
  private final StrategyProbe probe =
      new StrategyProbe(new IndicatorCalculator(IndicatorSettings.defaults()), regimes);

  /** Sideways between 990 and 1010 with a slow lift, so a close above the top is a breakout. */
  private final List<Candle> history = new ArrayList<>();

  @BeforeEach
  void setUp() {
    for (int i = 0; i < 700; i++) {
      history.add(candle(i, 1000 + (i % 2), 1010, 990, 1000 + ((i + 1) % 2)));
    }
    regime(MarketRegime.RANGING);
  }

  @Test
  void findsTheCloseThatBreaksOut() {
    Optional<StrategyProbe.Near> near = nearest(1005, false);

    assertThat(near).isPresent();
    assertThat(near.get().direction()).isEqualTo(Direction.LONG);
    // One usual candle is 20 points, so the steps are 2 points: the first one beyond 1010 is 1011.
    assertThat(near.get().price()).isEqualByComparingTo("1011");
  }

  @Test
  void theNearerSideWins() {
    assertThat(nearest(993, false).orElseThrow().direction()).isEqualTo(Direction.SHORT);
  }

  @Test
  void aChoppyMarketHasNoTrade() {
    regime(MarketRegime.CHAOTIC);

    assertThat(nearest(1005, false)).isEmpty();
  }

  @Test
  void aTradeAgainstTheTrendIsPassedOver() {
    regime(MarketRegime.TRENDING_DOWN);

    assertThat(nearest(1005, true).orElseThrow().direction()).isEqualTo(Direction.SHORT);
  }

  @Test
  void tooFarAwayOrTooLittleHistoryShowsNothing() {
    history.replaceAll(c ->
        c.openTime().isBefore(START.plus(Duration.ofHours(685))) ? withRange(c, 1100, 900) : c);
    assertThat(nearest(1000, false)).as("the edges are five usual candles away").isEmpty();

    history.subList(0, 690).clear();
    assertThat(nearest(1005, false)).isEmpty();
  }

  /** Asks the breakout rule with the running candle at a price. */
  private Optional<StrategyProbe.Near> nearest(double price, boolean withTrendOnly) {
    AdoptedStrategy breakout =
        new AdoptedStrategy(
            1,
            "BTCUSD",
            TradingStyle.SWING,
            SetupFamily.BREAKOUT,
            Timeframe.H1,
            Map.of("lookback", 20, "trend", 50),
            BigDecimal.TEN,
            BigDecimal.TEN,
            BigDecimal.ZERO,
            12,
            "abc",
            START,
            null,
            withTrendOnly,
            null);
    Candle running = candle(700, 1000, Math.max(1000, price), Math.min(1000, price), price);
    return probe.nearest(StrategyInForce.single(breakout), history, running, TICK);
  }

  private void regime(MarketRegime regime) {
    RegimeAssessment read = mock(RegimeAssessment.class);
    when(read.regime()).thenReturn(regime);
    when(regimes.classify(any())).thenReturn(read);
  }

  private static Candle withRange(Candle c, double high, double low) {
    return new Candle(
        c.symbol(),
        c.timeframe(),
        c.openTime(),
        c.open(),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        c.close(),
        c.volume());
  }

  private static Candle candle(int i, double open, double high, double low, double close) {
    return new Candle(
        "BTCUSD",
        Timeframe.H1,
        START.plus(Duration.ofHours(i)),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }
}
