package ai.tradepilot.analysis.indicator;

import ai.tradepilot.common.domain.Candle;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.ta4j.core.BarSeries;
import org.ta4j.core.BaseBarSeriesBuilder;
import org.ta4j.core.num.DoubleNumFactory;

/**
 * Builds a ta4j bar series from stored candles and wraps the indicators the platform uses (Adapter
 * pattern: our {@link Candle} records in, our {@link IndicatorSnapshot} out, so the rest of the
 * code never sees ta4j types).
 */
@Component
public class IndicatorCalculator {

  private static final Logger log = LoggerFactory.getLogger(IndicatorCalculator.class);

  private final IndicatorSettings settings;

  /**
   * @param settings indicator settings
   */
  public IndicatorCalculator(IndicatorSettings settings) {
    this.settings = settings;
  }

  /** Returns the settings in use. */
  public IndicatorSettings settings() {
    return settings;
  }

  /**
   * Computes indicators over candles of one instrument and timeframe.
   *
   * @param candles closed candles, oldest first, without gaps
   * @return the indicator series
   * @throws IllegalArgumentException if there are fewer candles than {@code minBars}
   */
  public IndicatorSeries calculate(List<Candle> candles) {
    if (candles.size() < settings.minBars()) {
      throw new IllegalArgumentException(
          "Need at least %d candles, got %d".formatted(settings.minBars(), candles.size()));
    }
    Candle first = candles.getFirst();
    BarSeries series =
        new BaseBarSeriesBuilder()
            .withName(first.symbol() + "-" + first.timeframe().code())
            .withNumFactory(DoubleNumFactory.getInstance())
            .build();
    for (Candle candle : candles) {
      series
          .barBuilder()
          .timePeriod(candle.timeframe().duration())
          .endTime(candle.closeTime())
          .openPrice(candle.open())
          .highPrice(candle.high())
          .lowPrice(candle.low())
          .closePrice(candle.close())
          .volume(candle.volume())
          .add();
    }
    int percentileBars =
        (int) Math.max(1, settings.percentileWindow().dividedBy(first.timeframe().duration()));
    log.debug(
        "Built {} bar series of {} bars (percentile window {} bars)",
        series.getName(),
        series.getBarCount(),
        percentileBars);
    return new IndicatorSeries(series, candles, settings, percentileBars);
  }
}
