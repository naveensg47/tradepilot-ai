package ai.tradepilot.tracker.slow;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The slow rule itself, without any I/O (ADR-0130): join a close beyond the last days' high or low,
 * with a wide stop and a target at half its distance.
 *
 * <p>It must stay the same as the rule tested on past prices ({@code near.py} of the study), so the
 * new results can be compared with the old ones.
 */
public final class SlowTradeRules {

  /** Decimals kept in prices. */
  private static final int PRICE_SCALE = 4;

  private static final BigDecimal HUNDRED = new BigDecimal("100");
  private static final BigDecimal FUNDING_HOURS = new BigDecimal("8");

  private SlowTradeRules() {}

  /**
   * Which way the candle at {@code index} breaks out: it must close above every high, or below
   * every low, of the {@code lookbackHours} candles before it.
   *
   * @param candles 1 hour candles, oldest first
   * @param index the candle that just closed
   * @param settings the rule's numbers
   * @return the direction to trade, or empty when there is no breakout or too little history
   */
  public static Optional<Direction> breakout(
      List<Candle> candles, int index, SlowTradeSettings settings) {
    if (index + 1 < settings.candlesNeeded()) {
      return Optional.empty();
    }
    List<Candle> before = candles.subList(index - settings.lookbackHours(), index);
    BigDecimal close = candles.get(index).close();
    if (close.compareTo(highest(before)) > 0) {
      return Optional.of(Direction.LONG);
    }
    return close.compareTo(lowest(before)) < 0 ? Optional.of(Direction.SHORT) : Optional.empty();
  }

  /**
   * How far the price usually travels in a day: high minus low of every 24 hour window ending in
   * the last {@code rangeDays} days, averaged.
   *
   * @param candles 1 hour candles, oldest first
   * @param index the last candle counted; needs {@link SlowTradeSettings#candlesNeeded()} candles
   * @param settings the rule's numbers
   * @return the average day range in points
   */
  static BigDecimal dayRange(List<Candle> candles, int index, SlowTradeSettings settings) {
    int windows = settings.rangeDays() * SlowTradeSettings.DAY;
    BigDecimal sum = BigDecimal.ZERO;
    for (int end = index - windows + 1; end <= index; end++) {
      List<Candle> day = candles.subList(end - SlowTradeSettings.DAY + 1, end + 1);
      sum = sum.add(highest(day)).subtract(lowest(day));
    }
    return sum.divide(BigDecimal.valueOf(windows), PRICE_SCALE, RoundingMode.HALF_UP);
  }

  /**
   * Opens a trade at the open of the candle after the breakout.
   *
   * @param candles 1 hour candles, oldest first
   * @param signal index of the breakout candle; the next candle must exist
   * @param direction the way it broke out
   * @param settings the rule's numbers
   * @return the open trade, not stored yet
   */
  static SlowTrade open(
      List<Candle> candles, int signal, Direction direction, SlowTradeSettings settings) {
    Candle first = candles.get(signal + 1);
    BigDecimal range = dayRange(candles, signal, settings);
    BigDecimal sign = BigDecimal.valueOf(direction.sign());
    BigDecimal risk = range.multiply(settings.stopRanges()).multiply(sign);
    BigDecimal entry = first.open();
    return new SlowTrade(
        null,
        first.symbol(),
        direction,
        first.openTime(),
        entry,
        price(entry.subtract(risk)),
        price(entry.add(risk.multiply(settings.targetShare()))),
        range,
        SlowTradeStatus.OPEN,
        null,
        null,
        null,
        null);
  }

  /**
   * Checks a closed candle against an open trade. When one candle touches both the stop and the
   * target, the stop counts, because the order inside the candle is not known. A candle that opens
   * beyond the stop closes the trade at that worse open; the target never pays more than its price.
   *
   * @param trade the open trade
   * @param candle a candle from the entry candle on
   * @param settings costs
   * @return the closed trade, or the same trade when neither level was touched
   */
  static SlowTrade check(SlowTrade trade, Candle candle, SlowTradeSettings settings) {
    boolean isLong = trade.direction() == Direction.LONG;
    BigDecimal worst = isLong ? candle.low() : candle.high();
    BigDecimal best = isLong ? candle.high() : candle.low();
    int sign = trade.direction().sign();
    if (worst.compareTo(trade.stop()) * sign <= 0) {
      boolean jumped = candle.open().compareTo(trade.stop()) * sign < 0;
      return close(
          trade, SlowTradeStatus.STOPPED, jumped ? candle.open() : trade.stop(), candle, settings);
    }
    if (best.compareTo(trade.target()) * sign >= 0) {
      return close(trade, SlowTradeStatus.TARGET, trade.target(), candle, settings);
    }
    return trade;
  }

  /** Closes a trade and works out its costs and result. */
  private static SlowTrade close(
      SlowTrade trade,
      SlowTradeStatus status,
      BigDecimal exit,
      Candle candle,
      SlowTradeSettings settings) {
    long hours = Duration.between(trade.openedAt(), candle.closeTime()).toHours();
    BigDecimal funding =
        settings
            .fundingPctPer8h()
            .multiply(BigDecimal.valueOf(hours))
            .divide(FUNDING_HOURS, MathContext.DECIMAL64);
    BigDecimal cost =
        price(
            trade
                .entry()
                .multiply(settings.costPct(trade.symbol()).add(funding))
                .divide(HUNDRED, MathContext.DECIMAL64));
    BigDecimal points =
        exit.subtract(trade.entry())
            .multiply(BigDecimal.valueOf(trade.direction().sign()))
            .subtract(cost);
    BigDecimal risk = trade.entry().subtract(trade.stop()).abs();
    return new SlowTrade(
        trade.id(),
        trade.symbol(),
        trade.direction(),
        trade.openedAt(),
        trade.entry(),
        trade.stop(),
        trade.target(),
        trade.dayRange(),
        status,
        candle.closeTime(),
        exit,
        cost,
        points.divide(risk, PRICE_SCALE, RoundingMode.HALF_UP));
  }

  /** Highest high of the candles. */
  private static BigDecimal highest(List<Candle> candles) {
    return candles.stream().map(Candle::high).reduce(BigDecimal::max).orElseThrow();
  }

  /** Lowest low of the candles. */
  private static BigDecimal lowest(List<Candle> candles) {
    return candles.stream().map(Candle::low).reduce(BigDecimal::min).orElseThrow();
  }

  /** Rounds a price for storage. */
  private static BigDecimal price(BigDecimal value) {
    return value.setScale(PRICE_SCALE, RoundingMode.HALF_UP);
  }
}
