package ai.tradepilot.execution.trade;

import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@link TradeRepository} kept in memory, for tests. */
public class InMemoryTradeRepository implements TradeRepository {
  @Override
  public void updateWithEvent(ManagedTrade trade, TradeEventType type, String detail, Instant at) {
    update(trade);
    appendEvent(trade.id(), type, detail, at);
  }

  /** Stored trades by id. */
  public final Map<Long, ManagedTrade> trades = new LinkedHashMap<>();

  /** The audit log, in order. */
  public final List<TradeEvent> events = new ArrayList<>();

  private long nextId = 1;

  /** {@inheritDoc} */
  @Override
  public Optional<ManagedTrade> insert(ManagedTrade trade) {
    boolean exists =
        trades.values().stream().anyMatch(t -> t.preTradeCheckId() == trade.preTradeCheckId());
    if (exists) {
      return Optional.empty();
    }
    ManagedTrade saved = trade.withId(nextId++);
    trades.put(saved.id(), saved);
    return Optional.of(saved);
  }

  /** {@inheritDoc} */
  @Override
  public void update(ManagedTrade trade) {
    trades.put(trade.id(), trade);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ManagedTrade> find(long id) {
    return Optional.ofNullable(trades.get(id));
  }

  /** {@inheritDoc} */
  @Override
  public List<ManagedTrade> findLive() {
    return trades.values().stream().filter(t -> t.status().isLive()).toList();
  }

  /** {@inheritDoc} Every trade here is a testnet one. */
  @Override
  public List<ManagedTrade> closedUncorrected(
      UUID userId, ExchangeVenue venue, Instant closedBefore) {
    return trades.values().stream()
        .filter(t -> t.userId().equals(userId) && venue == ExchangeVenue.TESTNET)
        .filter(t -> t.status() == TradeStatus.CLOSED && t.closedAt().isBefore(closedBefore))
        .filter(t ->
            events(t.id()).stream().noneMatch(e -> e.type() == TradeEventType.RESULT_CORRECTED))
        .sorted(Comparator.comparing(ManagedTrade::closedAt).reversed())
        .toList();
  }

  /** {@inheritDoc} Every trade here is a testnet one. */
  @Override
  public List<ManagedTrade> recent(UUID userId, ExchangeVenue venue, TimeRange range, int limit) {
    return trades.values().stream()
        .filter(t -> t.userId().equals(userId))
        .filter(t ->
            t.status().isLive()
                || venue != ExchangeVenue.LIVE
                    && range.contains(t.closedAt() != null ? t.closedAt() : t.createdAt()))
        .sorted(Comparator.comparing(ManagedTrade::createdAt).reversed())
        .limit(limit)
        .toList();
  }

  /** {@inheritDoc} */
  @Override
  public Map<Long, ManagedTrade> byDecisions(UUID userId, Collection<Long> decisionIds) {
    Map<Long, ManagedTrade> out = new HashMap<>();
    trades.values().stream()
        .filter(t -> t.userId().equals(userId) && decisionIds.contains(t.decisionId()))
        .forEach(t -> out.put(t.decisionId(), t));
    return out;
  }

  /** {@inheritDoc} */
  @Override
  public void appendEvent(long tradeId, TradeEventType type, String detail, Instant at) {
    events.add(new TradeEvent((long) events.size() + 1, tradeId, type, detail, at));
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeEvent> events(long tradeId) {
    return events.stream().filter(e -> e.tradeId() == tradeId).toList();
  }

  /** Returns the only stored trade. */
  public ManagedTrade only() {
    if (trades.size() != 1) {
      throw new IllegalStateException("Expected one trade, found " + trades.size());
    }
    return trades.values().iterator().next();
  }

  private final Map<Long, BigDecimal> shifts = new LinkedHashMap<>();

  /** {@inheritDoc} */
  @Override
  public synchronized void recordPriceShift(long tradeId, BigDecimal shift) {
    shifts.put(tradeId, shift);
  }

  /** {@inheritDoc} */
  @Override
  public synchronized Optional<BigDecimal> priceShiftOf(long tradeId) {
    return Optional.ofNullable(shifts.get(tradeId));
  }
}
