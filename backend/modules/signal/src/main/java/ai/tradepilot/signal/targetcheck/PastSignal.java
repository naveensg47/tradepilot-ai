package ai.tradepilot.signal.targetcheck;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * The parts of a stored AI signal that the target check replays.
 *
 * @param timeframe candle size the signal was made on
 * @param holdFrame chart for the holding limit, independent of the entry window
 * @param candleOpenTime open time of the candle whose close produced it
 * @param direction long or short
 * @param entry limit entry price
 * @param stop stop-loss price
 * @param target1 the code's first target
 */
public record PastSignal(
    Timeframe timeframe,
    Timeframe holdFrame,
    Instant candleOpenTime,
    Direction direction,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target1) {

  /** Returns when the signal was known: the close of its candle. */
  public Instant signalTime() {
    return candleOpenTime.plus(timeframe.duration());
  }
}
