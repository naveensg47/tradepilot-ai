package ai.tradepilot.backtest.research.regime;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.regime.RegimeSettings;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Labels research history with the live classifier, fast enough for years of candles. */
class RegimeLabellerTest {

  private static final Instant START = Instant.parse("2025-01-01T00:00:00Z");

  private final RegimeLabeller labeller =
      new RegimeLabeller(
          IndicatorSettings.defaults(), new RegimeClassifier(RegimeSettings.defaults()), 2500);

  @Test
  void labelsEveryCandleAfterTheWarmUpWithTrendsRangesAndShocks() {
    List<Candle> candles = walk(Timeframe.M15, 20_000, 3);

    byte[] labels = labeller.label(Timeframe.M15, candles);

    assertThat(labels).hasSize(candles.size());
    assertThat(labels[0]).isEqualTo(RegimeLabels.UNKNOWN);
    Set<MarketRegime> seen = EnumSet.noneOf(MarketRegime.class);
    for (int i = 1; i < labels.length; i++) {
      assertThat(labels[i]).isNotEqualTo(RegimeLabels.UNKNOWN);
      seen.add(RegimeLabels.regime(labels[i]));
    }
    assertThat(seen).contains(MarketRegime.TRENDING_UP, MarketRegime.TRENDING_DOWN);
    assertThat(seen).contains(MarketRegime.RANGING, MarketRegime.CHAOTIC);
  }

  @Test
  void tooFewCandlesGiveNoLabels() {
    byte[] labels = labeller.label(Timeframe.H1, walk(Timeframe.H1, 100, 1));

    assertThat(labels).hasSize(100).containsOnly(RegimeLabels.UNKNOWN);
  }

  @Test
  void twoYearsOfFiveMinuteCandlesTakeSeconds() {
    List<Candle> candles = walk(Timeframe.M5, 2 * 365 * 288, 5);
    long started = System.nanoTime();

    labeller.label(Timeframe.M5, candles);

    assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(60_000);
  }

  /** A random walk with slow trends and an occasional shock candle. */
  private static List<Candle> walk(Timeframe tf, int n, long seed) {
    Random r = new Random(seed);
    List<Candle> out = new ArrayList<>(n);
    double price = 95_000;
    for (int i = 0; i < n; i++) {
      double drift = 40 * Math.sin(i / 700.0);
      double shock = r.nextInt(2000) == 0 ? 3000 * (r.nextBoolean() ? 1 : -1) : 0;
      double open = price;
      double close = open + drift + shock + r.nextGaussian() * 80;
      double high = Math.max(open, close) + r.nextDouble() * 30;
      double low = Math.min(open, close) - r.nextDouble() * 30;
      out.add(
          new Candle(
              "BTCUSD",
              tf,
              START.plus(tf.duration().multipliedBy(i)),
              bd(open),
              bd(high),
              bd(low),
              bd(close),
              bd(10)));
      price = close;
    }
    return out;
  }

  private static BigDecimal bd(double v) {
    return BigDecimal.valueOf(Math.round(v * 10) / 10.0);
  }
}
