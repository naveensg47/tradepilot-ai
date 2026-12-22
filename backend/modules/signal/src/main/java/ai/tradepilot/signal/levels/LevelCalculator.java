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
 *   <li><b>Stop</b>: just beyond the last confirmed swing low (long) or swing high (short), by a
 *       buffer of {@code stopBufferAtr}, and never closer than {@code minStopAtr} so noise does not
 *       hit it (ADR-0029: market structure). Without a swing point the window's extreme is used.
 *       With R targets the stop is also kept within {@code maxStopAtr}.
 *   <li><b>Targets</b>, two modes:
 *       <ul>
 *         <li><b>R multiples</b> (Intraday, Swing): 1R, 2R and 3R, where R is the entry-to-stop
 *             distance; reward-to-risk is the room to the nearest barrier (the first swing high
 *             above a long) divided by R, capped.
 *         <li><b>Price points</b> (Scalp, ADR-0029): the trader's own target, for example 200 BTC
 *             points; targets at 1x, 1.5x and 2x it. Reward-to-risk is the first target, or the
 *             room to a nearer barrier, divided by R. The stop is not squeezed: a structure that
 *             needs a wider stop simply gives a low reward-to-risk and is skipped.
 *       </ul>
 *   <li>A barrier closer than {@code openRoomAtr} counts as open room: the price is at a fresh
 *       extreme and testing it.
 * </ul>
 *
 * <p>The stop is rounded away from the entry and targets to the nearest tick, so rounding never
 * makes the risk smaller than computed.
 */
@Component
public class LevelCalculator {

  private static final BigDecimal ONE_AND_HALF = new BigDecimal("1.5");
  private static final BigDecimal TWO = BigDecimal.valueOf(2);

  private final SignalSettings settings;

  /**
   * @param settings level rules
   */
  public LevelCalculator(SignalSettings settings) {
    this.settings = settings;
  }

  /**
   * Computes the levels of one trade idea with R-multiple targets.
   *
   * @param direction trade direction
   * @param entry entry price
   * @param indicators indicators at the entry candle (ATR and structure)
   * @param tickSize the instrument's minimum price step
   * @return the levels
   * @throws IllegalArgumentException when ATR is not positive
   */
  public TradeLevels calculate(
      Direction direction, BigDecimal entry, IndicatorSnapshot indicators, BigDecimal tickSize) {
    return calculate(direction, entry, indicators, tickSize, null);
  }

  /**
   * Computes the levels of one trade idea.
   *
   * @param direction trade direction
   * @param entry entry price
   * @param indicators indicators at the entry candle (ATR and structure)
   * @param tickSize the instrument's minimum price step
   * @param targetPoints the trader's target in price points (Scalp), or {@code null} for R targets
   * @return the levels
   * @throws IllegalArgumentException when ATR is not positive
   */
  public TradeLevels calculate(
      Direction direction,
      BigDecimal entry,
      IndicatorSnapshot indicators,
      BigDecimal tickSize,
      BigDecimal targetPoints) {
    return calculate(direction, entry, indicators, tickSize, targetPoints, 0);
  }

  /**
   * Computes the levels of one trade idea with a stop at least a given distance away (ADR-0118).
   *
   * @param direction trade direction
   * @param entry entry price
   * @param indicators indicators at the entry candle (ATR and structure)
   * @param tickSize the instrument's minimum price step
   * @param targetPoints the trader's target in price points (Scalp), or {@code null} for R targets
   * @param minStop the closest stop allowed, in price points; 0 for none
   * @return the levels
   * @throws IllegalArgumentException when ATR is not positive
   */
  public TradeLevels calculate(
      Direction direction,
      BigDecimal entry,
      IndicatorSnapshot indicators,
      BigDecimal tickSize,
      BigDecimal targetPoints,
      double minStop) {
    BigDecimal atr = BigDecimal.valueOf(indicators.atr14());
    if (atr.signum() <= 0) {
      throw new IllegalArgumentException("ATR must be positive to place a stop");
    }
    boolean isLong = direction == Direction.LONG;
    boolean points = targetPoints != null && targetPoints.signum() > 0;
    BigDecimal anchor = BigDecimal.valueOf(stopAnchor(indicators, isLong));
    BigDecimal buffer = atr.multiply(settings.stopBufferAtr());

    BigDecimal structuralDistance =
        isLong ? entry.subtract(anchor.subtract(buffer)) : anchor.add(buffer).subtract(entry);
    BigDecimal distance = structuralDistance.max(atr.multiply(settings.minStopAtr()));
    if (!points) {
      distance = distance.min(atr.multiply(settings.maxStopAtr()));
    }
    distance = distance.max(BigDecimal.valueOf(minStop));
    BigDecimal stop =
        roundToTick(
            isLong ? entry.subtract(distance) : entry.add(distance),
            tickSize,
            isLong ? RoundingMode.FLOOR : RoundingMode.CEILING);
    BigDecimal risk = entry.subtract(stop).abs();

    double barrierValue = isLong ? indicators.resistance() : indicators.support();
    BigDecimal barrier = barrierValue > 0 ? BigDecimal.valueOf(barrierValue) : null;
    BigDecimal room =
        barrier == null ? null : (isLong ? barrier.subtract(entry) : entry.subtract(barrier));
    boolean openRoom =
        room == null
            || room.signum() <= 0
            || room.compareTo(atr.multiply(settings.openRoomAtr())) < 0;

    BigDecimal unit = points ? targetPoints : risk;
    BigDecimal t1 = target(entry, unit, BigDecimal.ONE, direction, tickSize);
    BigDecimal t2 = target(entry, unit, points ? ONE_AND_HALF : TWO, direction, tickSize);
    BigDecimal t3 = target(entry, unit, points ? TWO : BigDecimal.valueOf(3), direction, tickSize);

    BigDecimal rewardToRisk;
    if (points) {
      BigDecimal reward = openRoom ? targetPoints : room.min(targetPoints);
      rewardToRisk = reward.divide(risk, 2, RoundingMode.DOWN).min(settings.maxRewardToRisk());
    } else {
      rewardToRisk =
          openRoom
              ? settings.maxRewardToRisk()
              : room.divide(risk, 2, RoundingMode.DOWN).min(settings.maxRewardToRisk());
    }

    return new TradeLevels(
        entry,
        stop,
        t1,
        t2,
        t3,
        risk,
        rewardToRisk,
        openRoom ? null : roundToTick(barrier, tickSize, RoundingMode.HALF_UP));
  }

  /**
   * Where the stop is anchored: the last confirmed swing point beyond the entry, else the extreme
   * of the swing window (older stored decisions have no swing points).
   */
  private static double stopAnchor(IndicatorSnapshot s, boolean isLong) {
    if (isLong) {
      return s.pivotLow() > 0 ? s.pivotLow() : s.swingLow();
    }
    return s.pivotHigh() > 0 ? s.pivotHigh() : s.swingHigh();
  }

  /** Target at {@code multiple} × {@code unit} in the trade's direction. */
  private static BigDecimal target(
      BigDecimal entry,
      BigDecimal unit,
      BigDecimal multiple,
      Direction direction,
      BigDecimal tickSize) {
    BigDecimal move = unit.multiply(multiple).multiply(BigDecimal.valueOf(direction.sign()));
    return roundToTick(entry.add(move), tickSize, RoundingMode.HALF_UP);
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
