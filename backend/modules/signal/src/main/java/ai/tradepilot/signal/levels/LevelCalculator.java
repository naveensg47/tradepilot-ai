package ai.tradepilot.signal.levels;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.SignalSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Computes entry, stop-loss and targets by code (ADR-0014: AI for judgement, code for numbers).
 *
 * <ul>
 *   <li><b>Stop</b>: just beyond the swing low (long) or swing high (short), by a buffer of 0.25
 *       ATR, then clamped to between 1 and 3 ATR from the entry so it is neither inside the noise
 *       nor absurdly far.
 *   <li><b>Targets</b>: 1R, 2R and 3R, where R is the entry-to-stop distance.
 *   <li><b>Reward-to-risk</b>: room to the opposing swing level (resistance for a long) divided by
 *       R. At a fresh high or low there is no opposing level, so the room counts as open (3R).
 * </ul>
 *
 * <p>The stop is rounded away from the entry and targets to the nearest tick, so rounding never
 * makes the risk smaller than computed.
 */
@Component
public class LevelCalculator {

  private final SignalSettings settings;

  /**
   * @param settings level rules
   */
  public LevelCalculator(SignalSettings settings) {
    this.settings = settings;
  }

  /**
   * Computes the levels of one trade idea.
   *
   * @param direction trade direction
   * @param entry entry price
   * @param indicators indicators at the entry candle (ATR and swing levels)
   * @param tickSize the instrument's minimum price step
   * @return the levels
   * @throws IllegalArgumentException when ATR is not positive
   */
  public TradeLevels calculate(
      Direction direction, BigDecimal entry, IndicatorSnapshot indicators, BigDecimal tickSize) {
    BigDecimal atr = BigDecimal.valueOf(indicators.atr14());
    if (atr.signum() <= 0) {
      throw new IllegalArgumentException("ATR must be positive to place a stop");
    }
    BigDecimal swingHigh = BigDecimal.valueOf(indicators.swingHigh());
    BigDecimal swingLow = BigDecimal.valueOf(indicators.swingLow());
    BigDecimal buffer = atr.multiply(settings.stopBufferAtr());
    boolean isLong = direction == Direction.LONG;

    BigDecimal structuralDistance =
        isLong ? entry.subtract(swingLow.subtract(buffer)) : swingHigh.add(buffer).subtract(entry);
    BigDecimal distance =
        clamp(
            structuralDistance,
            atr.multiply(settings.minStopAtr()),
            atr.multiply(settings.maxStopAtr()));
    BigDecimal stop =
        roundToTick(
            isLong ? entry.subtract(distance) : entry.add(distance),
            tickSize,
            isLong ? RoundingMode.FLOOR : RoundingMode.CEILING);
    BigDecimal risk = entry.subtract(stop).abs();

    BigDecimal opposing = isLong ? swingHigh : swingLow;
    BigDecimal room = isLong ? opposing.subtract(entry) : entry.subtract(opposing);
    boolean openRoom = room.compareTo(atr.multiply(settings.openRoomAtr())) < 0;
    BigDecimal rewardToRisk =
        openRoom
            ? settings.maxRewardToRisk()
            : room.divide(risk, 2, RoundingMode.DOWN).min(settings.maxRewardToRisk());

    return new TradeLevels(
        entry,
        stop,
        target(entry, risk, 1, direction, tickSize),
        target(entry, risk, 2, direction, tickSize),
        target(entry, risk, 3, direction, tickSize),
        risk,
        rewardToRisk,
        openRoom ? null : roundToTick(opposing, tickSize, RoundingMode.HALF_UP));
  }

  /** Target at {@code multiple} × R in the trade's direction. */
  private static BigDecimal target(
      BigDecimal entry, BigDecimal risk, int multiple, Direction direction, BigDecimal tickSize) {
    BigDecimal move = risk.multiply(BigDecimal.valueOf((long) multiple * direction.sign()));
    return roundToTick(entry.add(move), tickSize, RoundingMode.HALF_UP);
  }

  /** Keeps {@code value} between {@code min} and {@code max}. */
  private static BigDecimal clamp(BigDecimal value, BigDecimal min, BigDecimal max) {
    return value.max(min).min(max);
  }

  /**
   * Rounds a price to a multiple of the tick size.
   *
   * @param price the price
   * @param tickSize minimum price step
   * @param mode rounding direction
   * @return the rounded price, with the tick size's scale
   */
  public static BigDecimal roundToTick(BigDecimal price, BigDecimal tickSize, RoundingMode mode) {
    BigDecimal ticks = price.divide(tickSize, 0, mode);
    return ticks.multiply(tickSize).setScale(Math.max(0, tickSize.stripTrailingZeros().scale()));
  }
}
