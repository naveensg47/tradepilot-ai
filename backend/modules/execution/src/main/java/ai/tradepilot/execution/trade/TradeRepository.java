package ai.tradepilot.execution.trade;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of real trades and their audit log. */
public interface TradeRepository {

  /**
   * Stores a new trade; a second trade for the same discipline check is ignored (idempotency).
   *
   * @param trade the trade, without id
   * @return the stored trade with its id, or empty if the check already has a trade
   */
  Optional<ManagedTrade> insert(ManagedTrade trade);

  /**
   * Stores every changeable field of a trade.
   *
   * @param trade the trade, with id
   */
  void update(ManagedTrade trade);

  /** Commit the reconciled state and its audit event together. */
  void updateWithEvent(ManagedTrade trade, TradeEventType type, String detail, Instant at);

  /**
   * One trade.
   *
   * @param id trade id
   * @return the trade
   */
  Optional<ManagedTrade> find(long id);

  /**
   * Trades reconciliation still follows, oldest first.
   *
   * @return live trades of every account
   */
  List<ManagedTrade> findLive();

  /**
   * The newest trades of one account.
   *
   * @param userId account
   * @param limit maximum rows
   * @return trades, newest first
   */
  List<ManagedTrade> recent(UUID userId, int limit);

  /**
   * Appends a step to a trade's audit log.
   *
   * @param tradeId the trade
   * @param type kind of step
   * @param detail what happened
   * @param at when
   */
  void appendEvent(long tradeId, TradeEventType type, String detail, Instant at);

  /**
   * A trade's audit log.
   *
   * @param tradeId the trade
   * @return steps, oldest first
   */
  List<TradeEvent> events(long tradeId);
}
