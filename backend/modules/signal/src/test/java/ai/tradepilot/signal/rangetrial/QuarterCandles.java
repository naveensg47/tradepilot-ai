package ai.tradepilot.signal.rangetrial;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Made-up 15 minute candles for the tests of this package. */
final class QuarterCandles {

  static final String SYMBOL = "BTCUSD";

  /** A Sunday; {@link RangeTrialRule#CANDLES} candles later it is a Friday. */
  static final Instant START = Instant.parse("2026-11-01T00:00:00Z");

  static final IndicatorCalculator INDICATORS =
      new IndicatorCalculator(IndicatorSettings.defaults());

  private QuarterCandles() {}

  /** The candle {@code index} quarters after {@link #START}. */
  static Candle candle(int index, double open, double high, double low, double close) {
    return new Candle(
        SYMBOL,
        Timeframe.M15,
        START.plus(Duration.ofMinutes(15L * index)),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }

  /**
   * A changeable list of sideways candles, one short of what the rule needs: a range from 900 to
   * 1100 drawn by one tall candle, then small steps up and down around {@code level}.
   */
  static List<Candle> sideways(double level) {
    List<Candle> candles = new ArrayList<>();
    for (int i = 0; i < RangeTrialRule.CANDLES - 1; i++) {
      double close = i % 2 == 0 ? level + 1 : level - 1;
      double high = i == 200 ? 1100 : level + 2;
      double low = i == 200 ? 900 : level - 2;
      candles.add(candle(i, level, high, low, close));
    }
    return candles;
  }

  /** The candles with a newest one that closes at {@code close}. */
  static List<Candle> endingAt(double level, double close) {
    List<Candle> candles = sideways(level);
    candles.add(
        candle(
            candles.size(), level, Math.max(level, close) + 1, Math.min(level, close) - 1, close));
    return candles;
  }
}
