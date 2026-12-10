package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/**
 * The rules one trading style sets (ADR-0029). Everything else (risk per trade, leverage cap, daily
 * loss limit, the discipline layer, the kill switch) is the same for every style.
 *
 * @param timeframe candle size the style's signals use, for example {@code 5m}
 * @param minConviction lowest AI conviction (1-5) that may trade
 * @param minRewardToRisk smallest reward-to-risk to the first target or the nearest barrier
 * @param stopBufferAtr stop distance beyond the swing point, in ATR
 * @param minStopAtr closest stop allowed, in ATR (noise floor)
 * @param maxStopAtr farthest stop allowed with R targets, in ATR
 * @param targetPoints first target in price points per instrument (Scalp); an instrument not listed
 *     uses R-multiple targets
 */
public record StyleProfile(
    String timeframe,
    int minConviction,
    BigDecimal minRewardToRisk,
    BigDecimal stopBufferAtr,
    BigDecimal minStopAtr,
    BigDecimal maxStopAtr,
    Map<String, BigDecimal> targetPoints) {

  /** Validates the values and copies the map. */
  public StyleProfile {
    Objects.requireNonNull(timeframe, "timeframe");
    Timeframe.fromCode(timeframe);
    Objects.requireNonNull(minRewardToRisk, "minRewardToRisk");
    Objects.requireNonNull(stopBufferAtr, "stopBufferAtr");
    Objects.requireNonNull(minStopAtr, "minStopAtr");
    Objects.requireNonNull(maxStopAtr, "maxStopAtr");
    if (minConviction < 1 || minConviction > 5) {
      throw new IllegalArgumentException("minConviction must be 1-5");
    }
    if (minRewardToRisk.compareTo(BigDecimal.ONE) < 0) {
      throw new IllegalArgumentException("minRewardToRisk must be at least 1 (ADR-0029)");
    }
    if (minStopAtr.compareTo(maxStopAtr) > 0) {
      throw new IllegalArgumentException("minStopAtr must not exceed maxStopAtr");
    }
    targetPoints = targetPoints == null ? Map.of() : Map.copyOf(targetPoints);
    targetPoints
        .values()
        .forEach(p -> {
          if (p.signum() <= 0) {
            throw new IllegalArgumentException("targetPoints must be positive");
          }
        });
  }

  /** Returns the candle size as a {@link Timeframe}. */
  public Timeframe candleSize() {
    return Timeframe.fromCode(timeframe);
  }

  /**
   * Returns the point target of one instrument.
   *
   * @param symbol instrument symbol
   * @return the first target in price points, or {@code null} for R-multiple targets
   */
  public BigDecimal targetPointsOf(String symbol) {
    return targetPoints.get(symbol);
  }
}
