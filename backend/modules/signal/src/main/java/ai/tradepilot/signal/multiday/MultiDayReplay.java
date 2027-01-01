package ai.tradepilot.signal.multiday;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** The multi-day rule for replays of past days (ADR-0200): the live rule, without any orders. */
public final class MultiDayReplay {

  private MultiDayReplay() {}

  /**
   * A trade the rule would have started.
   *
   * @param direction buy or sell
   * @param levels entry, stop and target
   */
  public record Start(Direction direction, TradeLevels levels) {}

  /**
   * What the rule said at the close of a candle.
   *
   * @param candles 1 hour candles, oldest first; the last one just closed
   * @param settings the rule's numbers
   * @param tick the instrument's tick size
   * @return the trade, or empty when nothing started or there are too few candles
   */
  public static Optional<Start> at(
      List<Candle> candles, MultiDaySettings settings, BigDecimal tick) {
    return MultiDayRule.breakout(candles, settings)
        .map(direction ->
            new Start(
                direction,
                MultiDayRule.levels(
                    direction,
                    candles.getLast().close(),
                    MultiDayRule.dayRange(candles, settings),
                    tick,
                    settings)));
  }
}
