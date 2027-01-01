package ai.tradepilot.execution.manager;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.autopilot.RealMarketFrame;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Puts a missing stop-loss back on the exchange (ADR-0155). The app watches every stop itself, but
 * only while it runs; a trade whose stop is gone on the exchange is unprotected once the computer
 * sleeps.
 *
 * <p>Reconciliation calls it on every pass, under the lock shared with the trade manager. What
 * keeps it safe:
 *
 * <ul>
 *   <li><b>Never on one look.</b> The stop must be missing on two passes in a row, and is looked
 *       for once more right before a new one is sent: a stop that just fired is also not on the
 *       book.
 *   <li><b>Never a second stop.</b> Each try has its own client order id, looked up before it is
 *       used, so a lost answer is found rather than sent again. If the old stop shows up after all,
 *       it is kept and the put-back one cancelled.
 *   <li><b>Never a new position.</b> The order can only reduce, for the contracts still open. It is
 *       cancelled when its trade ends and replaced when part of the trade was taken off.
 *   <li><b>Never looser.</b> It goes where the trade's stop is now, not where it started.
 *   <li><b>Price already past it.</b> The trade is closed at market, as the stop would have done.
 * </ul>
 */
@Component
public class StopRestorer {

  private static final Logger log = LoggerFactory.getLogger(StopRestorer.class);

  /** Most stops put back for one trade; far more than any real case, so a fault cannot run on. */
  static final int MAX_STOPS = 20;

  /** What still protects the trade while its stop is missing. */
  private static final String WATCHING =
      " The app keeps trying and watches the stop itself, but only while it runs.";

  private final ExchangeGateway exchange;
  private final TradeRepository trades;
  private final TradeManagementRepository plans;
  private final RealMarketFrame frame;
  private final TradeManager manager;
  private final Clock clock;

  /** Open trades whose stop was missing on the last pass. */
  private final Set<Long> missing = new HashSet<>();

  /** Stops sent without an answer: what to record once the order is seen on the book. */
  private final Map<Long, String> unanswered = new HashMap<>();

  /** Why a stop could not be put back, in plain words, per trade. */
  private final Map<Long, String> troubles = new HashMap<>();

  /**
   * @param exchange the trading venue
   * @param trades trade audit log
   * @param plans where each trade's stop is now and how many contracts are open
   * @param frame how far out a testnet trade's stop sits on the exchange (ADR-0113)
   * @param manager closes a trade whose price is already past the missing stop
   * @param clock time source
   */
  public StopRestorer(
      ExchangeGateway exchange,
      TradeRepository trades,
      TradeManagementRepository plans,
      RealMarketFrame frame,
      TradeManager manager,
      Clock clock) {
    this.exchange = exchange;
    this.trades = trades;
    this.plans = plans;
    this.frame = frame;
    this.manager = manager;
    this.clock = clock;
  }

  /**
   * One pass: cancels put-back stops that are no longer needed, then puts missing ones back. The
   * caller holds the {@link ai.tradepilot.execution.trade.TradeLock}. Never throws for one trade's
   * trouble.
   *
   * @param owner the account trading on the exchange, or {@code null}
   * @param live every live trade, as stored now
   * @param positions open positions, read before {@code orders}
   * @param orders open orders
   * @return the open orders after this pass's changes
   */
  public List<ExchangeOrder> keep(
      UUID owner, List<ManagedTrade> live, List<Position> positions, List<ExchangeOrder> orders) {
    List<Long> ids = live.stream().map(ManagedTrade::id).toList();
    missing.retainAll(ids);
    unanswered.keySet().retainAll(ids);
    troubles.keySet().retainAll(ids);
    List<ExchangeOrder> book = new ArrayList<>(orders);
    cancelLeftOver(live, positions, book);
    for (ManagedTrade t : live) {
      if (t.status() != TradeStatus.OPEN || !t.userId().equals(owner)) {
        continue;
      }
      try {
        protect(t, positions, book);
      } catch (RuntimeException e) {
        log.error("Trade {} {}: could not check or put back its stop", t.id(), t.symbol(), e);
        troubles.put(t.id(), " Delta did not answer when the app tried to put it back." + WATCHING);
      }
    }
    return List.copyOf(book);
  }

  /**
   * Why the last try to put a trade's stop back did not work.
   *
   * @param tradeId the trade
   * @return a sentence starting with a space, or an empty text when there was no trouble
   */
  public String trouble(long tradeId) {
    return troubles.getOrDefault(tradeId, "");
  }

  /**
   * Cancels put-back stops whose trade has ended. Unlike a bracket's stop, Delta may keep them, and
   * one left behind could close the next trade in that market. One is kept while a position is open
   * that no live trade explains: it can only reduce it.
   */
  private void cancelLeftOver(
      List<ManagedTrade> live, List<Position> positions, List<ExchangeOrder> book) {
    for (ExchangeOrder o : List.copyOf(book)) {
      if (!isPutBack(o)
          || live.stream().anyMatch(t -> isPutBackFor(o, t) && t.status() == TradeStatus.OPEN)) {
        continue;
      }
      boolean held = positions.stream().anyMatch(p -> p.symbol().equals(o.symbol()) && p.isOpen());
      boolean explained = live.stream().anyMatch(t -> t.symbol().equals(o.symbol()));
      if (!held || explained) {
        cancel(o, book);
      }
    }
  }

  /** Checks one open trade's stop and puts it back when it is really missing. */
  private void protect(ManagedTrade t, List<Position> positions, List<ExchangeOrder> book) {
    Optional<TradeManagement> plan = plans.find(t.id());
    long contracts = plan.map(TradeManagement::openContracts).orElse(t.filledContracts());
    boolean busy =
        plan.filter(m -> m.hasPending() || m.stage() == ManagementStage.EXITING).isPresent();
    if (busy || !holds(t, contracts, positions)) {
      missing.remove(t.id()); // A part or the whole trade is being closed, or the sizes differ.
      return;
    }
    BigDecimal stop = plan.map(TradeManagement::stopNow).orElse(t.stopPrice());
    List<ExchangeOrder> stops = stopsOf(t, book);
    if (stops.isEmpty()) {
      if (missing.add(t.id())) {
        log.warn("Trade {} {}: stop-loss missing on Delta; looking again", t.id(), t.symbol());
        return;
      }
      putBack(t, contracts, stop, true, book);
      return;
    }
    missing.remove(t.id());
    troubles.remove(t.id());
    Optional<ExchangeOrder> own = stops.stream().filter(o -> isPutBackFor(o, t)).findFirst();
    String told = unanswered.remove(t.id());
    if (own.isEmpty()) {
      return;
    }
    if (told != null) {
      record(t, told);
    }
    List<ExchangeOrder> originals = originals(stops);
    if (!originals.isEmpty()) {
      // A returning bracket can arrive one leg at a time; the put-back stop stays until then.
      if (!cover(originals, contracts)) {
        return;
      }
      log.warn("Trade {} {}: the first stop is back; keeping only that one", t.id(), t.symbol());
      // Only one of the two may have followed the trade, so set the one that stays first.
      BigDecimal price = onExchange(t, stop);
      List<ExchangeOrder> updated = new ArrayList<>();
      for (ExchangeOrder leg : originals) {
        ExchangeOrder edited = exchange.editStopPrice(t.symbol(), leg.exchangeOrderId(), price);
        if (edited == null
            || edited.exchangeOrderId() != leg.exchangeOrderId()
            || edited.state() == OrderState.CANCELLED
            || edited.state() == OrderState.FILLED) {
          return;
        }
        // Bare acknowledgements retain the observed leg. An explicit quantity supersedes it; an
        // unfilled size that Delta leaves out reads as zero, which no working stop has.
        boolean sized = edited.size() > 0 && edited.unfilledSize() > 0;
        updated.add(sized ? edited : leg);
        if (sized && t.matchesStop(edited)) {
          book.replaceAll(o -> o.exchangeOrderId() == leg.exchangeOrderId() ? edited : o);
        }
      }
      if (cover(updated, contracts)) {
        cancel(own.get(), book);
      }
    } else if (own.get().size() != contracts && cancel(own.get(), book)) {
      log.info("Trade {} {}: new stop for {} contracts", t.id(), t.symbol(), contracts);
      putBack(t, contracts, stop, false, book);
    }
  }

  /** The stops the app did not put back itself, each once. */
  private static List<ExchangeOrder> originals(List<ExchangeOrder> stops) {
    Set<Long> seen = new HashSet<>();
    return stops.stream().filter(o -> !isPutBack(o) && seen.add(o.exchangeOrderId())).toList();
  }

  /**
   * Whether these stops together cover a position. Delta does not document the size it reports for
   * a bracket's stop, so one without a size counts as covering all of it.
   */
  private static boolean cover(List<ExchangeOrder> stops, long contracts) {
    return stops.stream().anyMatch(o -> o.size() <= 0)
        || stops.stream().mapToLong(o -> Math.max(0, Math.min(o.unfilledSize(), o.size()))).sum()
            >= contracts;
  }

  /**
   * Sends a new stop-loss, after a last look at the exchange.
   *
   * @param tell whether the trader hears about it; not when a put-back stop only changes its size
   */
  private void putBack(
      ManagedTrade t, long contracts, BigDecimal stop, boolean tell, List<ExchangeOrder> book) {
    // Orders first, then positions: a position still open after its stop was not on the book means
    // the stop did not just fire in between.
    List<ExchangeOrder> now = stopsOf(t, exchange.getOpenOrders());
    if (!now.isEmpty()) {
      book.addAll(now);
      return;
    }
    if (!holds(t, contracts, exchange.getPositions())) {
      log.info("Trade {} {}: position changed; no stop put back", t.id(), t.symbol());
      return;
    }
    BigDecimal onExchange = onExchange(t, stop);
    BigDecimal price = triggerPrice(t.symbol());
    if (price.subtract(onExchange).signum() * t.direction().sign() <= 0) {
      closeNow(t, price, onExchange);
      return;
    }
    Optional<String> clientId = nextClientId(t);
    if (clientId.isEmpty()) {
      return;
    }
    String what =
        "The stop-loss was missing on Delta. The app put it back at %s for %d %s%s."
            .formatted(
                stop.toPlainString(),
                contracts,
                contracts == 1 ? "contract" : "contracts",
                onExchange.compareTo(stop) == 0
                    ? ""
                    : " (on Delta a little further out, at %s)"
                        .formatted(onExchange.toPlainString()));
    if (tell) {
      unanswered.put(t.id(), what);
    }
    ExchangeOrder order;
    try {
      order =
          exchange.placeStopLoss(
              t.symbol(), t.direction().exitSide(), contracts, onExchange, clientId.get());
    } catch (ExchangeRejectedException e) {
      unanswered.remove(t.id());
      log.warn("Trade {}: Delta refused the stop: {} ({})", t.id(), e.getMessage(), e.errorCode());
      refused(t, e.errorCode());
      return;
    }
    unanswered.remove(t.id());
    if (order.state() == OrderState.CANCELLED) {
      refused(t, "cancelled");
      return;
    }
    missing.remove(t.id());
    troubles.remove(t.id());
    if (order.state() == OrderState.FILLED) {
      log.info("Trade {} {}: the put-back stop fired at once", t.id(), t.symbol());
      return; // The next pass records the close.
    }
    book.add(order);
    if (tell) {
      record(t, what);
    }
  }

  /** Where a trade's stop sits on the exchange: a little further out on the testnet (ADR-0113). */
  private BigDecimal onExchange(ManagedTrade t, BigDecimal stop) {
    return frame.exchangeStop(t, stop, exchange.getInstrument(t.symbol()).tickSize());
  }

  /** Closes a trade at market because the price is already past its missing stop. */
  private void closeNow(ManagedTrade t, BigDecimal price, BigDecimal onExchange) {
    boolean sent =
        manager.closeWithoutStop(
            t,
            "The stop-loss was missing on Delta and the price (%s) is already past it (%s)."
                .formatted(price.toPlainString(), onExchange.toPlainString()));
    if (!sent) {
      troubles.put(
          t.id(),
          " The price is already past it and Delta refused to close the trade. Close it on Delta.");
    }
  }

  /** Remembers that Delta refused the stop; the next pass tries again. */
  private void refused(ManagedTrade t, String code) {
    troubles.put(t.id(), " Delta refused to take it back (%s).".formatted(code) + WATCHING);
  }

  /** Writes the put-back stop to the trade's history, which also sends the phone message. */
  private void record(ManagedTrade t, String what) {
    trades.appendEvent(t.id(), TradeEventType.STOP_RESTORED, what, clock.instant());
    log.warn("Trade {} {}: {}", t.id(), t.symbol(), what);
  }

  /**
   * The first client order id not used for this trade yet, or empty when an earlier one is still on
   * its way (its answer was lost) or fired.
   */
  private Optional<String> nextClientId(ManagedTrade t) {
    for (int n = 1; n <= MAX_STOPS; n++) {
      String id = TradeManager.STOP_PREFIX + t.id() + "-" + n;
      Optional<ExchangeOrder> used = exchange.findOrder(id);
      if (used.isEmpty()) {
        return Optional.of(id);
      }
      if (used.get().state() != OrderState.CANCELLED) {
        log.info("Trade {}: stop {} is {}; waiting for it", t.id(), id, used.get().state());
        return Optional.empty();
      }
    }
    log.error("Trade {} {}: {} stops were lost; not sending more", t.id(), t.symbol(), MAX_STOPS);
    troubles.put(t.id(), " It keeps disappearing. Check the trade on Delta.");
    return Optional.empty();
  }

  /** The mark price now, which Delta's stops trigger on, else the last trade. */
  private BigDecimal triggerPrice(String symbol) {
    Ticker ticker = exchange.getTicker(symbol);
    return Objects.requireNonNull(
        ticker.markPrice() != null ? ticker.markPrice() : ticker.lastPrice(), "no price on Delta");
  }

  /** Cancels a put-back stop; {@code false} when it was already gone or fired. */
  private boolean cancel(ExchangeOrder o, List<ExchangeOrder> book) {
    try {
      ExchangeOrder after = exchange.cancelOrder(o.symbol(), o.exchangeOrderId());
      // Reconciliation uses this snapshot to block new entries while orphan orders remain.
      if (after == null
          || after.exchangeOrderId() != o.exchangeOrderId()
          || (after.symbol() != null && !o.symbol().equals(after.symbol()))
          || (after.state() != OrderState.CANCELLED && after.state() != OrderState.FILLED)) {
        log.warn("Cancellation of put-back stop {} unconfirmed", o.exchangeOrderId());
        return false;
      }
      book.remove(o);
      return after.state() == OrderState.CANCELLED && after.filledSize() == 0;
    } catch (ExchangeRejectedException e) {
      log.warn(
          "Delta refused cancellation of put-back stop {} ({})",
          o.exchangeOrderId(),
          e.errorCode());
      return false;
    } catch (RuntimeException e) {
      log.warn("Could not cancel put-back stop {}: {}", o.exchangeOrderId(), e.getMessage());
      return false;
    }
  }

  /** Whether the exchange holds exactly this trade's open contracts, on its side. */
  private static boolean holds(ManagedTrade t, long contracts, List<Position> positions) {
    long signed = t.direction() == Direction.LONG ? contracts : -contracts;
    return contracts > 0
        && positions.stream().anyMatch(p -> p.symbol().equals(t.symbol()) && p.size() == signed);
  }

  /** The stop-loss orders of a trade's market. */
  private static List<ExchangeOrder> stopsOf(ManagedTrade t, List<ExchangeOrder> orders) {
    return orders.stream().filter(t::matchesStop).toList();
  }

  /** Whether this class placed the order. */
  private static boolean isPutBack(ExchangeOrder o) {
    return o.clientOrderId() != null && o.clientOrderId().startsWith(TradeManager.STOP_PREFIX);
  }

  /** Whether this class placed the order for one trade. */
  private static boolean isPutBackFor(ExchangeOrder o, ManagedTrade t) {
    return isPutBack(o)
        && TradeManager.tradeOf(o.clientOrderId()).filter(id -> id.equals(t.id())).isPresent();
  }
}
