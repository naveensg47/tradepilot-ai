package ai.tradepilot.analysis.setup;

import ai.tradepilot.common.strategy.SetupFamily;
import java.util.List;
import java.util.Map;

/**
 * The entry rules of every {@link SetupFamily}, as pure functions of candles up to the signal
 * candle (ADR-0030). The search and, later, live code use the same definitions, so a strategy that
 * passed the search trades the same way live.
 *
 * <ul>
 *   <li>{@code TREND_PULLBACK(fast, slow)}: fast EMA above slow EMA and close above the slow EMA;
 *       the candle dipped to the fast EMA and closed back above it as a green candle. Shorts mirror
 *       it.
 *   <li>{@code BREAKOUT(lookback, trend)}: the first close above the highest high of the previous
 *       {@code lookback} candles while the close is above the {@code trend} EMA. Shorts mirror it.
 *   <li>{@code EMA_CROSS(fast, slow)}: the fast EMA crosses above (long) or below (short) the slow
 *       EMA.
 *   <li>{@code MEAN_REVERSION(level)}: RSI(14) climbs back above {@code level} (long) or falls back
 *       below {@code 100 - level} (short).
 *   <li>{@code SWEEP_RECLAIM(lookback)} (ADR-0067): the candle's low runs below the lowest low of
 *       the previous {@code lookback} candles (where stop orders sit) and the candle closes back
 *       above that low as a green candle: the sweep failed. Shorts mirror it above the highest
 *       high.
 *   <li>{@code TREND_DIP(trend, level)} (ADR-0067): the close is above the {@code trend} EMA and
 *       RSI(14) climbs back above {@code level} after a dip below it: a short pullback inside an
 *       uptrend is over. Shorts mirror it below the EMA with {@code 100 - level}.
 * </ul>
 */
public final class SetupRules {

  private SetupRules() {}

  /**
   * The parameter sets the search tries for each family.
   *
   * @param family setup family
   * @return parameter maps
   */
  public static List<Map<String, Integer>> grid(SetupFamily family) {
    return switch (family) {
      case TREND_PULLBACK -> List.of(Map.of("fast", 9, "slow", 21), Map.of("fast", 20, "slow", 50));
      case BREAKOUT ->
          List.of(Map.of("lookback", 20, "trend", 50), Map.of("lookback", 55, "trend", 200));
      case EMA_CROSS -> List.of(Map.of("fast", 9, "slow", 21), Map.of("fast", 20, "slow", 50));
      case MEAN_REVERSION -> List.of(Map.of("level", 25), Map.of("level", 30));
      case SWEEP_RECLAIM -> List.of(Map.of("lookback", 20), Map.of("lookback", 50));
      case TREND_DIP ->
          List.of(
              Map.of("trend", 50, "level", 40),
              Map.of("trend", 50, "level", 35),
              Map.of("trend", 200, "level", 40),
              Map.of("trend", 200, "level", 35));
    };
  }

  /**
   * The signal of one family over every candle: {@code +1} long, {@code -1} short, {@code 0} none.
   * The signal at {@code i} is known at candle {@code i}'s close.
   *
   * @param family setup family
   * @param params its parameters
   * @param ind indicators of the candles
   * @return signals by index
   * @throws IllegalArgumentException when a parameter is missing or not positive
   */
  public static byte[] signals(
      SetupFamily family, Map<String, Integer> params, IndicatorCache ind) {
    Bars b = ind.bars();
    int n = b.size();
    byte[] out = new byte[n];
    switch (family) {
      case TREND_PULLBACK -> {
        double[] fast = ind.ema(param(params, "fast"));
        double[] slow = ind.ema(param(params, "slow"));
        for (int i = 1; i < n; i++) {
          if (Double.isNaN(fast[i]) || Double.isNaN(slow[i])) {
            continue;
          }
          double c = b.close(i);
          if (fast[i] > slow[i]
              && c > slow[i]
              && b.low(i) <= fast[i]
              && c > fast[i]
              && c > b.open(i)) {
            out[i] = 1;
          } else if (fast[i] < slow[i]
              && c < slow[i]
              && b.high(i) >= fast[i]
              && c < fast[i]
              && c < b.open(i)) {
            out[i] = -1;
          }
        }
      }
      case BREAKOUT -> {
        int lookback = param(params, "lookback");
        double[] hi = ind.highestBefore(lookback);
        double[] lo = ind.lowestBefore(lookback);
        double[] trend = ind.ema(param(params, "trend"));
        for (int i = 1; i < n; i++) {
          if (Double.isNaN(hi[i - 1]) || Double.isNaN(trend[i])) {
            continue;
          }
          double c = b.close(i);
          if (c > hi[i] && b.close(i - 1) <= hi[i - 1] && c > trend[i]) {
            out[i] = 1;
          } else if (c < lo[i] && b.close(i - 1) >= lo[i - 1] && c < trend[i]) {
            out[i] = -1;
          }
        }
      }
      case EMA_CROSS -> {
        double[] fast = ind.ema(param(params, "fast"));
        double[] slow = ind.ema(param(params, "slow"));
        for (int i = 1; i < n; i++) {
          if (Double.isNaN(fast[i - 1]) || Double.isNaN(slow[i - 1])) {
            continue;
          }
          if (fast[i - 1] <= slow[i - 1] && fast[i] > slow[i]) {
            out[i] = 1;
          } else if (fast[i - 1] >= slow[i - 1] && fast[i] < slow[i]) {
            out[i] = -1;
          }
        }
      }
      case MEAN_REVERSION -> {
        int level = param(params, "level");
        if (level >= 50) {
          throw new IllegalArgumentException("level must be below 50");
        }
        double[] rsi = ind.rsi();
        for (int i = 1; i < n; i++) {
          if (Double.isNaN(rsi[i - 1])) {
            continue;
          }
          if (rsi[i - 1] < level && rsi[i] >= level) {
            out[i] = 1;
          } else if (rsi[i - 1] > 100 - level && rsi[i] <= 100 - level) {
            out[i] = -1;
          }
        }
      }
      case SWEEP_RECLAIM -> {
        int lookback = param(params, "lookback");
        double[] hi = ind.highestBefore(lookback);
        double[] lo = ind.lowestBefore(lookback);
        for (int i = 1; i < n; i++) {
          if (Double.isNaN(hi[i]) || Double.isNaN(lo[i])) {
            continue;
          }
          double c = b.close(i);
          if (b.low(i) < lo[i] && c > lo[i] && c > b.open(i)) {
            out[i] = 1;
          } else if (b.high(i) > hi[i] && c < hi[i] && c < b.open(i)) {
            out[i] = -1;
          }
        }
      }
      case TREND_DIP -> {
        int level = param(params, "level");
        if (level >= 50) {
          throw new IllegalArgumentException("level must be below 50");
        }
        double[] trend = ind.ema(param(params, "trend"));
        double[] rsi = ind.rsi();
        for (int i = 1; i < n; i++) {
          if (Double.isNaN(rsi[i - 1]) || Double.isNaN(trend[i])) {
            continue;
          }
          double c = b.close(i);
          if (c > trend[i] && rsi[i - 1] < level && rsi[i] >= level) {
            out[i] = 1;
          } else if (c < trend[i] && rsi[i - 1] > 100 - level && rsi[i] <= 100 - level) {
            out[i] = -1;
          }
        }
      }
    }
    return out;
  }

  /** A required positive parameter. */
  private static int param(Map<String, Integer> params, String name) {
    Integer value = params.get(name);
    if (value == null || value < 1) {
      throw new IllegalArgumentException("Parameter " + name + " must be a positive number");
    }
    return value;
  }
}
