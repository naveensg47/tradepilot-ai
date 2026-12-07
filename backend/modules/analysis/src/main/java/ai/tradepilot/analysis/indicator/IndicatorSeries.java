package ai.tradepilot.analysis.indicator;

import ai.tradepilot.common.domain.Candle;
import java.util.List;
import org.ta4j.core.BarSeries;
import org.ta4j.core.Indicator;
import org.ta4j.core.indicators.ATRIndicator;
import org.ta4j.core.indicators.MACDIndicator;
import org.ta4j.core.indicators.RSIIndicator;
import org.ta4j.core.indicators.adx.ADXIndicator;
import org.ta4j.core.indicators.adx.MinusDIIndicator;
import org.ta4j.core.indicators.adx.PlusDIIndicator;
import org.ta4j.core.indicators.averages.EMAIndicator;
import org.ta4j.core.indicators.averages.SMAIndicator;
import org.ta4j.core.indicators.bollinger.BollingerBandFacade;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.indicators.helpers.VolumeIndicator;
import org.ta4j.core.indicators.numeric.NumericIndicator;
import org.ta4j.core.num.Num;

/**
 * All indicators of one instrument's candle history, ready to read at any bar. ta4j indicators are
 * lazy and cache their values, so reading many bars (as the regime classifier does) stays cheap.
 *
 * <p>Created by {@link IndicatorCalculator}; not thread-safe, use it within one analysis.
 */
public final class IndicatorSeries {

  private final List<Candle> candles;
  private final IndicatorSettings settings;
  private final int percentileBars;
  private final Indicator<Num> ema20;
  private final Indicator<Num> ema50;
  private final Indicator<Num> ema200;
  private final Indicator<Num> rsi;
  private final MACDIndicator macd;
  private final Indicator<Num> macdSignal;
  private final NumericIndicator macdHistogram;
  private final Indicator<Num> adx;
  private final Indicator<Num> plusDi;
  private final Indicator<Num> minusDi;
  private final Indicator<Num> atr;
  private final BollingerBandFacade bollinger;
  private final Indicator<Num> volumeSma;

  /**
   * @param series ta4j bar series built from {@code candles}
   * @param candles the same candles, oldest first
   * @param settings indicator settings
   * @param percentileBars number of bars in the percentile window
   */
  IndicatorSeries(
      BarSeries series, List<Candle> candles, IndicatorSettings settings, int percentileBars) {
    this.candles = List.copyOf(candles);
    this.settings = settings;
    this.percentileBars = percentileBars;
    ClosePriceIndicator close = new ClosePriceIndicator(series);
    this.ema20 = new EMAIndicator(close, 20);
    this.ema50 = new EMAIndicator(close, 50);
    this.ema200 = new EMAIndicator(close, 200);
    this.rsi = new RSIIndicator(close, 14);
    this.macd = new MACDIndicator(close, 12, 26);
    this.macdSignal = macd.getSignalLine(9);
    this.macdHistogram = macd.getHistogram(9);
    this.adx = new ADXIndicator(series, 14);
    this.plusDi = new PlusDIIndicator(series, 14);
    this.minusDi = new MinusDIIndicator(series, 14);
    this.atr = new ATRIndicator(series, 14);
    this.bollinger = new BollingerBandFacade(close, 20, 2);
    this.volumeSma = new SMAIndicator(new VolumeIndicator(series), 20);
  }

  /** Returns the number of bars. */
  public int size() {
    return candles.size();
  }

  /** Returns the index of the newest bar. */
  public int lastIndex() {
    return candles.size() - 1;
  }

  /** Returns the candles behind this series, oldest first. */
  public List<Candle> candles() {
    return candles;
  }

  /**
   * Reads every indicator at one bar.
   *
   * @param index bar index, 1 to {@link #lastIndex()}
   * @return the snapshot
   */
  public IndicatorSnapshot snapshotAt(int index) {
    if (index < 1 || index > lastIndex()) {
      throw new IndexOutOfBoundsException("Bar index " + index + " outside 1.." + lastIndex());
    }
    Candle candle = candles.get(index);
    double closeValue = candle.close().doubleValue();
    double atrValue = value(atr, index);
    double previousAtr = value(atr, index - 1);
    double previousClose = candles.get(index - 1).close().doubleValue();
    int slopeFrom = Math.max(0, index - settings.slopeBars());
    double ema50Then = value(ema50, slopeFrom);
    double volumeAverage = value(volumeSma, index);

    return new IndicatorSnapshot(
        closeValue,
        value(ema20, index),
        value(ema50, index),
        value(ema200, index),
        ema50Then == 0 ? 0 : (value(ema50, index) - ema50Then) / ema50Then * 100,
        value(rsi, index),
        value(macd, index),
        value(macdSignal, index),
        value(macdHistogram, index),
        value(adx, index),
        value(plusDi, index),
        value(minusDi, index),
        atrValue,
        atrPct(index),
        percentile(index, this::atrPct),
        bandWidth(index),
        percentile(index, this::bandWidth),
        value(bollinger.percentB(), index),
        volumeAverage == 0 ? 0 : candle.volume().doubleValue() / volumeAverage,
        swingHigh(index),
        swingLow(index),
        previousAtr == 0
            ? 0
            : (candle.high().doubleValue() - candle.low().doubleValue()) / previousAtr,
        previousAtr == 0 ? 0 : Math.abs(candle.open().doubleValue() - previousClose) / previousAtr);
  }

  /** ATR as a percentage of the close; normalised so percentiles ignore the price level. */
  private double atrPct(int index) {
    double close = candles.get(index).close().doubleValue();
    return close == 0 ? 0 : value(atr, index) / close * 100;
  }

  /** Bollinger band width in percent of the middle band. */
  private double bandWidth(int index) {
    return value(bollinger.bandwidth(), index);
  }

  /**
   * Percentile rank (0-100) of the value at {@code index} among the values of the preceding
   * percentile window, including itself (ties count half). Bars before the indicators are stable
   * are left out.
   */
  private double percentile(int index, java.util.function.IntToDoubleFunction metric) {
    int from = Math.max(30, index - percentileBars + 1);
    if (from >= index) {
      return 50;
    }
    double current = metric.applyAsDouble(index);
    double rank = 0;
    int total = 0;
    for (int i = from; i <= index; i++) {
      total++;
      double v = metric.applyAsDouble(i);
      if (v < current) {
        rank += 1;
      } else if (v == current) {
        rank += 0.5; // mid-rank for ties, so a flat history reads as the 50th percentile
      }
    }
    return rank * 100.0 / total;
  }

  /** Highest high of the swing window ending at {@code index}. */
  private double swingHigh(int index) {
    double high = Double.NEGATIVE_INFINITY;
    for (int i = Math.max(0, index - settings.swingBars() + 1); i <= index; i++) {
      high = Math.max(high, candles.get(i).high().doubleValue());
    }
    return high;
  }

  /** Lowest low of the swing window ending at {@code index}. */
  private double swingLow(int index) {
    double low = Double.POSITIVE_INFINITY;
    for (int i = Math.max(0, index - settings.swingBars() + 1); i <= index; i++) {
      low = Math.min(low, candles.get(i).low().doubleValue());
    }
    return low;
  }

  /** Reads an indicator as a double; NaN (not enough data yet) becomes 0. */
  private static double value(Indicator<Num> indicator, int index) {
    double v = indicator.getValue(index).doubleValue();
    return Double.isNaN(v) || Double.isInfinite(v) ? 0 : v;
  }
}
