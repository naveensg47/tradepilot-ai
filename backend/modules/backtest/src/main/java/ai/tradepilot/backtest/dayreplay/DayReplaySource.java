package ai.tradepilot.backtest.dayreplay;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Port: the stored plans, trades and target hits of one instrument over a day (ADR-0066). */
public interface DayReplaySource {

  /**
   * Plans that were armed at any moment of the window, oldest first.
   *
   * @param symbol instrument
   * @param from start of the window
   * @param to end of the window
   * @return plans armed before {@code to} that had not ended before {@code from}
   */
  List<DayPlan> plans(String symbol, Instant from, Instant to);

  /**
   * One account's trades that were live at any moment of the window, oldest first.
   *
   * @param userId account
   * @param symbol instrument
   * @param from start of the window
   * @param to end of the window
   * @return trades
   */
  List<DayTrade> trades(UUID userId, String symbol, Instant from, Instant to);

  /**
   * Targets those trades reached in the window, oldest first.
   *
   * @param userId account
   * @param symbol instrument
   * @param from start of the window
   * @param to end of the window
   * @return target hits
   */
  List<DayTargetHit> targetHits(UUID userId, String symbol, Instant from, Instant to);
}
