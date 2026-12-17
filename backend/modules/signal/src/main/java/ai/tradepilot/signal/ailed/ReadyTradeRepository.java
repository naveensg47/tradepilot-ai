package ai.tradepilot.signal.ailed;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Stores ready trades (ADR-0039, table {@code ready_trade}). */
public interface ReadyTradeRepository {

  /**
   * Stores a newly armed trade.
   *
   * @param trade the trade, without id
   * @return the trade with its id
   */
  ArmedTrade save(ArmedTrade trade);

  /**
   * Every trade still waiting, oldest first.
   *
   * @return the trades
   */
  List<ArmedTrade> findWaiting();

  /**
   * Closes a waiting trade, once: only a trade still {@code WAITING} changes.
   *
   * @param id the trade
   * @param status the new status
   * @param detail what happened, in plain words
   * @param at when
   * @return {@code true} when this call closed it
   */
  boolean close(long id, ReadyTradeStatus status, String detail, Instant at);

  /**
   * Links a fired trade to the decision it became.
   *
   * @param id the trade
   * @param decisionId the decision
   */
  void linkDecision(long id, long decisionId);

  /**
   * Stores a re-entry after a wick stop-out (ADR-0060) as already fired, at most once per stopped
   * trade.
   *
   * @param trade the re-entry, without an id
   * @param stoppedTradeId the trade whose stop a wick took
   * @param detail why it fired
   * @param at when
   * @return the stored re-entry, or empty when that trade already had one
   */
  Optional<ArmedTrade> saveReEntry(
      ArmedTrade trade, long stoppedTradeId, String detail, Instant at);

  /**
   * Notes on every ready trade that was claimed as fired before {@code firedBefore} but never got a
   * decision, that nothing was done with it (R07). The app stopped or failed between claiming the
   * trigger and checking the trade; it is not fired again, because the price that triggered it is
   * stale. Each row is noted once.
   *
   * @param firedBefore only trades fired before this time (leaves in-flight ones alone)
   * @param note the plain-language note to add
   * @return how many trades were noted
   */
  default int markUnacted(Instant firedBefore, String note) {
    return 0;
  }

  /**
   * Notes on one fired ready trade without a decision that nothing was done with it (R07).
   *
   * @param id ready trade id
   * @param note the plain-language note to add
   * @return whether the row was noted
   */
  default boolean markUnacted(long id, String note) {
    return false;
  }
}
