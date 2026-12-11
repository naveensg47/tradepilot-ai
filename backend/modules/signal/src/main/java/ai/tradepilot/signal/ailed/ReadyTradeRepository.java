package ai.tradepilot.signal.ailed;

import java.time.Instant;
import java.util.List;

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
}
