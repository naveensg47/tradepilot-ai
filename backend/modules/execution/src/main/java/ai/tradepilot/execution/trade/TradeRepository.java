package ai.tradepilot.execution.trade;

import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
   * Closed trades of one account whose result was never corrected, newest first (ADR-0154).
   *
   * @param userId owner
   * @param venue the Delta account they were made on
   * @param closedBefore only trades closed before this moment
   * @return the trades
   */
  List<ManagedTrade> closedUncorrected(UUID userId, ExchangeVenue venue, Instant closedBefore);

  /**
   * The newest trades of one account.
   *
   * @param userId account
   * @param limit maximum rows
   * @return trades, newest first
   */
  default List<ManagedTrade> recent(UUID userId, int limit) {
    return recent(userId, TimeRange.ANY, limit);
  }

  /**
   * One account's trades of a range (ADR-0117). A finished trade belongs to the moment it ended (or
   * was created, when it never opened), as in the reports. Trades still running are always
   * included, so a date filter can never hide an open position.
   *
   * @param userId account
   * @param range when the trade finished
   * @param limit maximum rows
   * @return trades, newest first
   */
  default List<ManagedTrade> recent(UUID userId, TimeRange range, int limit) {
    return recent(userId, null, range, limit);
  }

  /**
   * The same, for the finished trades of one Delta account only (ADR-0153). Trades still running
   * are included whichever account they are on, so this filter cannot hide an open position either.
   *
   * @param userId account
   * @param venue the Delta account, or {@code null} for both
   * @param range when the trade finished
   * @param limit maximum rows
   * @return trades, newest first
   */
  List<ManagedTrade> recent(UUID userId, ExchangeVenue venue, TimeRange range, int limit);

  /**
   * One account's trades made from the given decisions, however old they are. A decision leads to
   * at most one trade per account, because it is checked once per account.
   *
   * @param userId account
   * @param decisionIds the decisions
   * @return the trade per decision id; decisions without a trade are absent
   */
  Map<Long, ManagedTrade> byDecisions(UUID userId, Collection<Long> decisionIds);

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

  /**
   * Which Delta account a trade was sent to (ADR-0109).
   *
   * @param tradeId trade id
   * @return its account; the testnet for trades from before the choice existed
   */
  default ExchangeVenue venueOf(long tradeId) {
    return ExchangeVenue.TESTNET;
  }

  /**
   * Which Delta account each trade was sent to (ADR-0109).
   *
   * @param tradeIds trade ids
   * @return account per id; ids not found are left out
   */
  default Map<Long, ExchangeVenue> venuesOf(Collection<Long> tradeIds) {
    Map<Long, ExchangeVenue> out = new HashMap<>();
    tradeIds.forEach(id -> out.put(id, ExchangeVenue.TESTNET));
    return out;
  }

  /**
   * Records how far the trade's prices were moved from the real market's to the testnet's when it
   * was sent (ADR-0113): testnet price minus real-market price. Real-market levels plus this shift
   * give the trade's prices on the exchange.
   *
   * @param tradeId trade id
   * @param shift the move, zero when none was needed
   */
  default void recordPriceShift(long tradeId, BigDecimal shift) {}

  /**
   * The move recorded by {@link #recordPriceShift}.
   *
   * @param tradeId trade id
   * @return the shift, or empty for a trade on the real account or from before ADR-0113
   */
  default Optional<BigDecimal> priceShiftOf(long tradeId) {
    return Optional.empty();
  }
}
