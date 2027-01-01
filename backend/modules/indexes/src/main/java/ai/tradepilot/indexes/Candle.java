package ai.tradepilot.indexes;

import java.time.Instant;

/**
 * Prices of one stretch of time. Plain doubles: these feed averages and option formulas, not money
 * that is booked.
 *
 * @param start when it began
 * @param open first price
 * @param high highest price
 * @param low lowest price
 * @param close last price, still moving in the newest candle
 */
public record Candle(Instant start, double open, double high, double low, double close) {

  /** This candle and a later part of the same stretch together. */
  Candle with(Candle later) {
    return new Candle(
        start, open, Math.max(high, later.high), Math.min(low, later.low), later.close);
  }
}
