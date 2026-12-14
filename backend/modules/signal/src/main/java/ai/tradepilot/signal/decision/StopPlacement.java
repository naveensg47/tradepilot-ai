package ai.tradepilot.signal.decision;

import ai.tradepilot.common.domain.Direction;

/**
 * Port: moves a planned stop out of the places where stops are usually hunted (ADR-0060): just past
 * a recent swing low or high, just past a round number, or closer than the market's normal wick.
 * The stop only ever moves further from the entry, never closer. Tests and backtests use {@link
 * #NONE}, which keeps every stop as planned.
 */
public interface StopPlacement {

  /** Keeps every stop where it was planned. */
  StopPlacement NONE = (symbol, direction, entry, stop, atr) -> new Placed(stop, null);

  /**
   * Where the stop should go.
   *
   * @param symbol instrument
   * @param direction the trade's side
   * @param entry entry price
   * @param stop the planned stop
   * @param atr average candle range
   * @return the stop to use, with the reason when it moved
   */
  Placed place(String symbol, Direction direction, double entry, double stop, double atr);

  /**
   * A placed stop.
   *
   * @param stop the price
   * @param why why it moved, in plain words, or {@code null} when it did not
   */
  record Placed(double stop, String why) {

    /**
     * {@code true} when the stop moved.
     *
     * @return whether a reason was given
     */
    public boolean moved() {
      return why != null;
    }
  }
}
