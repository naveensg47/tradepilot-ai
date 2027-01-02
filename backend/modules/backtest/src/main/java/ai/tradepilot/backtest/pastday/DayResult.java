package ai.tradepilot.backtest.pastday;

import java.time.Instant;
import java.util.List;

/**
 * What became of a day (ADR-0200).
 *
 * @param trades the trades, oldest first
 * @param missed trades that were wanted but not taken, oldest first
 * @param notes what the reader must know to judge the result
 */
public record DayResult(List<DayTrade> trades, List<Missed> missed, List<String> notes) {

  /** Copies the lists. */
  public DayResult {
    trades = List.copyOf(trades);
    missed = List.copyOf(missed);
    notes = List.copyOf(notes);
  }

  /**
   * A trade that was wanted but not taken.
   *
   * @param at when it was wanted
   * @param what the trade in a few words
   * @param why why it was not taken
   */
  public record Missed(Instant at, String what, String why) {}
}
