package ai.tradepilot.signal.candidate;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Finds candidate setups with plain code rules, before any AI call (ADR-0029). Three patterns, each
 * only in the market it suits:
 *
 * <ul>
 *   <li><b>Trend pullback</b> (trending): the candle dipped into the EMA 20 zone (within 0.25 ATR)
 *       and closed back in the trend direction, still on the right side of the EMA 50, with RSI not
 *       stretched (40-70 for longs, 30-60 for shorts).
 *   <li><b>Breakout</b> (trending): the close broke the nearest swing high (long) or swing low
 *       (short) of the previous candle, with above-average volume (1.2x), and is not more than 2
 *       ATR away from the EMA 20 (not chasing).
 *   <li><b>Range reversal</b> (ranging): the close is near a Bollinger band edge (%B at most 0.2 or
 *       at least 0.8) with RSI stretched (40 or below, 60 or above) and the candle turned back.
 * </ul>
 *
 * <p>Chaotic markets give nothing. The detector is deliberately simple and transparent; the AI then
 * judges the full picture, and the style's stop and reward rules still apply. Pure logic, no I/O.
 */
@Component
public class SetupDetector {

  /** How close to the EMA 20 a pullback must reach, in ATR. */
  static final double PULLBACK_ZONE_ATR = 0.25;

  /** Volume a breakout needs, as a multiple of the 20-candle average. */
  static final double BREAKOUT_VOLUME = 1.2;

  /** A breakout further than this from the EMA 20, in ATR, is chasing. */
  static final double MAX_EXTENSION_ATR = 2.0;

  /**
   * Looks for a setup at one closed candle.
   *
   * @param regime regime label at the candle
   * @param candle the closed candle
   * @param now indicators at the candle
   * @param previous indicators at the candle before, or {@code null}
   * @return the setup, or empty
   */
  public Optional<DetectedSetup> detect(
      MarketRegime regime, Candle candle, IndicatorSnapshot now, IndicatorSnapshot previous) {
    if (regime == null || now.atr14() <= 0) {
      return Optional.empty();
    }
    return switch (regime) {
      case TRENDING_UP -> trend(Direction.LONG, candle, now, previous);
      case TRENDING_DOWN -> trend(Direction.SHORT, candle, now, previous);
      case RANGING -> range(candle, now);
      case CHAOTIC -> Optional.empty();
    };
  }

  /** Pullback first, then breakout, in the trend's direction. */
  private static Optional<DetectedSetup> trend(
      Direction d, Candle candle, IndicatorSnapshot s, IndicatorSnapshot prev) {
    boolean isLong = d == Direction.LONG;
    double open = candle.open().doubleValue();
    double high = candle.high().doubleValue();
    double low = candle.low().doubleValue();
    double close = s.close();
    double zone = PULLBACK_ZONE_ATR * s.atr14();
    boolean turned = isLong ? close > open : close < open;

    boolean touched = isLong ? low <= s.ema20() + zone : high >= s.ema20() - zone;
    boolean held = isLong ? close > s.ema50() : close < s.ema50();
    boolean calmRsi =
        isLong ? s.rsi14() >= 40 && s.rsi14() <= 70 : s.rsi14() >= 30 && s.rsi14() <= 60;
    if (touched && held && turned && calmRsi) {
      return Optional.of(
          new DetectedSetup(
              d,
              SetupType.TREND_PULLBACK,
              fmt(
                  "%s: price dipped to the 20-candle average (%.1f) in a %s trend and closed back %s",
                  isLong ? "Pullback buy" : "Pullback sell",
                  s.ema20(),
                  isLong ? "rising" : "falling",
                  isLong ? "up" : "down")));
    }

    if (prev != null) {
      double level = isLong ? prev.resistance() : prev.support();
      boolean broke = level > 0 && (isLong ? close > level : close < level);
      boolean volume = s.volumeRatio() >= BREAKOUT_VOLUME;
      boolean notChasing = Math.abs(close - s.ema20()) <= MAX_EXTENSION_ATR * s.atr14();
      if (broke && volume && notChasing && turned) {
        return Optional.of(
            new DetectedSetup(
                d,
                SetupType.BREAKOUT,
                fmt(
                    "Breakout: closed %s the last swing %s (%.1f) on %.1fx normal volume",
                    isLong ? "above" : "below", isLong ? "high" : "low", level, s.volumeRatio())));
      }
    }
    return Optional.empty();
  }

  /** Reversal from a band edge in a range. */
  private static Optional<DetectedSetup> range(Candle candle, IndicatorSnapshot s) {
    double open = candle.open().doubleValue();
    double close = s.close();
    if (s.bbPercentB() <= 0.2 && s.rsi14() <= 40 && close > open) {
      return Optional.of(
          new DetectedSetup(
              Direction.LONG,
              SetupType.RANGE_REVERSAL,
              fmt("Range buy: near the bottom of the range (RSI %.0f) and turning up", s.rsi14())));
    }
    if (s.bbPercentB() >= 0.8 && s.rsi14() >= 60 && close < open) {
      return Optional.of(
          new DetectedSetup(
              Direction.SHORT,
              SetupType.RANGE_REVERSAL,
              fmt("Range sell: near the top of the range (RSI %.0f) and turning down", s.rsi14())));
    }
    return Optional.empty();
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String fmt(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }
}
