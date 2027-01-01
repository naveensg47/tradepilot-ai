package ai.tradepilot.reconciliation;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingProperties;
import ai.tradepilot.execution.manager.StopRestorer;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.execution.manager.TradeManager;
import ai.tradepilot.execution.trade.ExchangeRecheck;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps every real trade in line with the exchange, which is the source of truth (ADR-0024). Runs
 * shortly after startup and then every 20 seconds:
 *
 * <ol>
 *   <li>reads the account's positions and open orders once;
 *   <li>moves each live trade along: an order whose answer was lost is looked up by its client
 *       order id; an entry that filled opens the trade; an entry still unfilled after one candle is
 *       cancelled (expired); a position that went flat closes the trade with its exit price, fees
 *       and profit, read from the order history;
 *   <li>compares the exchange with the trades: a position the app did not open, a size that
 *       differs, or an open trade without its stop-loss order pauses new trades until it clears. A
 *       missing stop is put back by the {@link StopRestorer} (ADR-0155).
 * </ol>
 *
 * <p>If the exchange cannot be read three times in a row, new trades pause too: the autopilot does
 * not add risk while it cannot see its positions.
 */
@Component
public class TradeReconciler implements ExchangeRecheck {

  private static final Logger log = LoggerFactory.getLogger(TradeReconciler.class);

  /** Failed reads in a row after which new trades pause. */
  static final int MAX_FAILED_READS = 3;

  /** Exit orders are searched from this long before the trade was created (clock differences). */
  private static final Duration HISTORY_SLACK = Duration.ofMinutes(1);

  private final ExchangeGateway exchange;
  private final TradeRepository trades;
  private final TradingAccountService accounts;
  private final ReconciliationStatus status;
  private final LivePriceBook prices;
  private final TradingProperties properties;
  private final Clock clock;
  private final TradeManagementRepository plans;
  private final TradeLock lock;
  private final StopRestorer stops;
  private int failedReads;

  /** Cancelled entries whose filled size was unclear on the last pass. */
  private final Set<Long> unclearEntries = new HashSet<>();

  /**
   * @param exchange the trading venue
   * @param trades trade store and audit log
   * @param accounts which account trades on the exchange
   * @param status the result the discipline layer reads
   * @param prices newest live prices (estimated exit when history has none)
   * @param properties timeouts and the stop requirement
   * @param clock time source
   * @param plans the trade manager's state (open size after a partial exit, why it closed)
   * @param lock lock shared with the trade manager
   * @param stops puts a missing stop-loss back (ADR-0155)
   */
  public TradeReconciler(
      ExchangeGateway exchange,
      TradeRepository trades,
      TradingAccountService accounts,
      ReconciliationStatus status,
      LivePriceBook prices,
      TradingProperties properties,
      Clock clock,
      TradeManagementRepository plans,
      TradeLock lock,
      StopRestorer stops) {
    this.exchange = exchange;
    this.trades = trades;
    this.accounts = accounts;
    this.status = status;
    this.prices = prices;
    this.properties = properties;
    this.clock = clock;
    this.plans = plans;
    this.lock = lock;
    this.stops = stops;
  }

  /** Scheduled entry point; never throws, so the schedule keeps running. */
  @Scheduled(
      initialDelayString = "${tradepilot.trading.reconcile-initial-delay:10s}",
      fixedDelayString = "${tradepilot.trading.reconcile-every:20s}")
  @SchedulerLock(name = "trade-reconciler", lockAtMostFor = "PT2M")
  public void run() {
    try {
      reconcile();
    } catch (RuntimeException e) {
      log.error("Reconciliation pass failed", e);
    }
  }

  /** One reconciliation pass, under the lock shared with the trade manager. */
  @Override
  public synchronized void reconcile() {
    status.invalidate();
    lock.run(this::pass);
  }

  /** The body of one pass. */
  private void pass() {
    Optional<UUID> exchangeAccount = accounts.designatedOwner();
    List<ManagedTrade> live =
        trades.findLive().stream()
            .filter(t -> exchangeAccount.filter(t.userId()::equals).isPresent())
            .toList();
    unclearEntries.retainAll(live.stream().map(ManagedTrade::id).toList());
    Set<UUID> users = new LinkedHashSet<>();
    exchangeAccount.ifPresent(users::add);
    live.forEach(t -> users.add(t.userId()));
    status.retainOnly(exchangeAccount.orElse(null));
    if (users.isEmpty()) {
      return;
    }
    if (!exchange.tradingConfigured()) {
      log.debug("No exchange key; skipping reconciliation");
      return;
    }
    List<Position> positions;
    List<ExchangeOrder> openOrders;
    try {
      positions = exchange.getPositions().stream().filter(Position::isOpen).toList();
      openOrders = exchange.getOpenOrders();
      failedReads = 0;
    } catch (RuntimeException e) {
      failedReads++;
      log.warn(
          "Reconciliation could not read Delta ({} in a row): {}", failedReads, e.getMessage());
      if (failedReads >= MAX_FAILED_READS) {
        users.forEach(u -> report(u, "The app cannot reach Delta to check your trades.", null));
      }
      return;
    }
    log.debug(
        "Reconciling {} live trade(s) against {} position(s) and {} open order(s)",
        live.size(),
        positions.size(),
        openOrders.size());
    Map<String, Position> bySymbol =
        positions.stream().collect(Collectors.toMap(Position::symbol, p -> p, (a, b) -> a));
    boolean incomplete = false;
    for (ManagedTrade trade : live) {
      try {
        follow(trade, bySymbol, openOrders);
      } catch (RuntimeException e) {
        incomplete = true;
        log.error("Could not reconcile trade {} ({})", trade.id(), trade.clientOrderId(), e);
      }
    }
    List<ManagedTrade> after = trades.findLive();
    if (properties.requireExchangeStop()) {
      openOrders = stops.keep(exchangeAccount.orElse(null), after, positions, openOrders);
    }
    for (UUID user : users) {
      report(
          user,
          incomplete
              ? "Some trades could not be reconciled."
              : mismatch(user, after, positions, openOrders),
          after);
    }
  }

  /** Moves one trade along according to its status. */
  private void follow(
      ManagedTrade trade, Map<String, Position> positions, List<ExchangeOrder> openOrders) {
    Instant now = clock.instant();
    Duration age = Duration.between(trade.createdAt(), now);
    switch (trade.status()) {
      case PLACING, UNCONFIRMED -> {
        if (age.compareTo(properties.confirmAfter()) >= 0) {
          confirm(trade, age, openOrders);
        }
      }
      case WAITING_FOR_ENTRY -> followEntry(trade, openOrders);
      case OPEN -> {
        Position p = positions.get(trade.symbol());
        if (p == null || !p.isOpen()) {
          close(trade);
        }
      }
      default -> {
        // Finished trades are not live; nothing to do.
      }
    }
  }

  /** Looks up an order whose placement answer was lost. */
  private void confirm(ManagedTrade trade, Duration age, List<ExchangeOrder> openOrders) {
    // A visible entry proves placement even while the client-id endpoint is unavailable.
    Optional<ExchangeOrder> order =
        openOrders.stream()
            .filter(o -> trade.clientOrderId().equals(o.clientOrderId()))
            .findFirst()
            .or(() -> exchange.findOrder(trade.clientOrderId()));
    if (order.isPresent()) {
      ExchangeOrder found = order.get();
      // A name Delta leaves out is no conflict; only a different one is.
      if ((found.clientOrderId() != null && !trade.clientOrderId().equals(found.clientOrderId()))
          || (found.symbol() != null && !trade.symbol().equals(found.symbol()))
          || found.side() != trade.direction().entrySide()
          || found.reduceOnly()
          || found.size() != trade.contracts()) {
        throw new IllegalStateException("Recovered order does not match the pending entry");
      }
      log.info("Trade {}: found order {} on Delta", trade.id(), order.get().exchangeOrderId());
      applyEntry(
          trade.withExchangeOrderId(order.get().exchangeOrderId(), clock.instant()),
          order.get(),
          false);
    } else if (age.compareTo(properties.giveUpAfter()) >= 0) {
      Instant now = clock.instant();
      String why = "The order never reached Delta, so no trade was opened.";
      trades.updateWithEvent(
          trade.withStatus(TradeStatus.REJECTED, why, now), TradeEventType.REJECTED, why, now);
      log.warn(
          "Trade {} ({}) not found on Delta after {}; marked rejected",
          trade.id(),
          trade.clientOrderId(),
          age);
    }
  }

  /** Follows an entry order resting on the book; cancels it once it has waited too long. */
  private void followEntry(ManagedTrade trade, List<ExchangeOrder> openOrders) {
    // Delta's own id decides; an order that only shares the client id comes second.
    Optional<ExchangeOrder> listed =
        openOrders.stream()
            .filter(o ->
                trade.clientOrderId().equals(o.clientOrderId())
                    || Objects.equals(trade.exchangeOrderId(), o.exchangeOrderId()))
            .min(
                Comparator.comparing(
                    o -> !Objects.equals(trade.exchangeOrderId(), o.exchangeOrderId())));
    Optional<ExchangeOrder> onBook = listed.filter(o -> isEntryOf(trade, o));
    boolean resting = onBook.isPresent();
    Instant now = clock.instant();
    boolean expired = false;
    // A missing unfilled_size decodes as zero. A working order cannot establish
    // a full fill. Look it up, but still cancel a visible order at expiry.
    Optional<ExchangeOrder> sized = onBook.filter(o -> hasRestingSize(trade, o));
    sized.ifPresent(o -> notePartialFill(trade, o, now));
    if (sized.isPresent() && now.isBefore(trade.entryExpiresAt())) {
      return;
    }
    if (resting && !now.isBefore(trade.entryExpiresAt())) {
      log.info("Trade {}: entry not filled by {}; cancelling", trade.id(), trade.entryExpiresAt());
      ExchangeOrder cancelled = exchange.cancelOrder(trade.symbol(), trade.exchangeOrderId());
      // Fills can arrive during cancellation. A matching terminal reply already establishes
      // the final size, even if the next client-id lookup would fail.
      long seen =
          Math.max(trade.filledContracts(), sized.map(ExchangeOrder::filledSize).orElse(0L));
      if (cancelled != null
          && cancelled.exchangeOrderId() == trade.exchangeOrderId()
          && trade.symbol().equals(cancelled.symbol())
          && trade.direction().entrySide() == cancelled.side()
          && !cancelled.reduceOnly()
          && cancelled.size() == trade.contracts()
          && cancelled.unfilledSize() >= 0
          && cancelled.filledSize() >= seen
          // Without a fill price the reply is incomplete: a left-out unfilled size reads as zero,
          // which would look like a full fill.
          && (cancelled.filledSize() == 0 || cancelled.averageFillPrice() != null)
          && (cancelled.state() == OrderState.CANCELLED
              || (cancelled.state() == OrderState.FILLED && cancelled.unfilledSize() == 0))) {
        applyEntry(trade, cancelled, true);
        return;
      }
      expired = true;
    }
    Optional<ExchangeOrder> order =
        listed.isPresent() && !resting ? listed : exchange.findOrder(trade.clientOrderId());
    if (order.isPresent() && !isEntryOf(trade, order.get())) {
      order = Optional.of(entryFromHistory(trade));
    }
    if (order.isEmpty()) {
      if (resting && sized.isEmpty()) {
        throw new IllegalStateException("Cannot verify the resting entry quantity");
      }
      log.warn("Trade {}: entry order {} not found on Delta", trade.id(), trade.clientOrderId());
      return;
    }
    // Cumulative fills cannot decrease. Include fills first observed during this same pass.
    long knownFilled =
        Math.max(trade.filledContracts(), sized.map(ExchangeOrder::filledSize).orElse(0L));
    if (order.get().filledSize() < knownFilled) {
      // Keep the entry live and block new entries through the existing incomplete-pass guard.
      throw new IllegalStateException(
          "Delta entry lookup reported fewer fills than already observed");
    }
    ExchangeOrder found = order.get();
    if ((found.state() == OrderState.OPEN || found.state() == OrderState.PENDING)
        && found.filledSize() > knownFilled) {
      // The lookup can be newer than the book, including during cancellation.
      if (found.size() != trade.contracts() || found.unfilledSize() <= 0) {
        throw new IllegalStateException("Cannot verify partial entry from Delta lookup");
      }
      notePartialFill(trade, found, now);
    }
    applyEntry(trade, found, expired);
  }

  /** Whether an order is this trade's entry. A name Delta leaves out is no conflict. */
  private static boolean isEntryOf(ManagedTrade trade, ExchangeOrder order) {
    return Objects.equals(trade.exchangeOrderId(), order.exchangeOrderId())
        && (order.clientOrderId() == null || trade.clientOrderId().equals(order.clientOrderId()))
        && (order.symbol() == null || trade.symbol().equals(order.symbol()))
        && order.side() == trade.direction().entrySide()
        && !order.reduceOnly();
  }

  /**
   * Finds the entry by Delta's own order id when the client id leads to another order. Without this
   * way out, a lasting conflict would keep new trades paused for good.
   *
   * @throws IllegalStateException when the finished orders do not show it either
   */
  private ExchangeOrder entryFromHistory(ManagedTrade trade) {
    return distinct(
            exchange.getOrderHistory(trade.symbol(), trade.createdAt().minus(HISTORY_SLACK)))
        .stream()
        .filter(o -> isEntryOf(trade, o))
        .findFirst()
        .orElseThrow(() ->
            new IllegalStateException("Delta returned a conflicting order for the waiting entry"));
  }

  private static boolean hasRestingSize(ManagedTrade trade, ExchangeOrder order) {
    return order.size() == trade.contracts()
        && order.unfilledSize() > 0
        && order.unfilledSize() <= order.size();
  }

  /**
   * Records part of a resting entry as filled, once per new fill (R05): the trade keeps waiting for
   * the rest, but the contracts already held show on the trades page and in the ledger. The entry's
   * bracket already protects them on the exchange.
   */
  private void notePartialFill(ManagedTrade trade, ExchangeOrder order, Instant now) {
    if (!hasRestingSize(trade, order)) {
      throw new IllegalStateException("Cannot verify the resting entry quantity");
    }
    long filled = order.filledSize();
    if (filled <= trade.filledContracts()) {
      return;
    }
    BigDecimal price =
        order.averageFillPrice() != null ? order.averageFillPrice() : trade.plannedEntry();
    trades.updateWithEvent(
        trade.partlyFilled(filled, price, now),
        TradeEventType.FILLED,
        "Entry partly filled: %d of %d contracts at %s; the rest still waits."
            .formatted(filled, trade.contracts(), price.toPlainString()),
        now);
    log.info(
        "Trade {} {}: entry partly filled, {} of {} contracts at {}",
        trade.id(),
        trade.symbol(),
        filled,
        trade.contracts(),
        price);
  }

  /**
   * Each order once (R06): overlapping history pages can return the same order twice, which would
   * count its fill and fee twice. Prefers a priced fill over a sparse cancellation, then the
   * largest fill.
   *
   * @param history orders as Delta returned them, newest first
   * @return the same orders without repeats
   */
  static List<ExchangeOrder> distinct(List<ExchangeOrder> history) {
    LinkedHashMap<Long, ExchangeOrder> byId = new LinkedHashMap<>();
    for (ExchangeOrder o : history) {
      byId.merge(o.exchangeOrderId(), o, TradeReconciler::betterSnapshot);
    }
    return List.copyOf(byId.values());
  }

  /** The copy of one order that says more about its fill. */
  private static ExchangeOrder betterSnapshot(ExchangeOrder first, ExchangeOrder next) {
    // An omitted unfilled_size on a cancellation can look like a full fill.
    if (unpricedCancellation(first) && pricedFill(next)) {
      return next;
    }
    if (unpricedCancellation(next) && pricedFill(first)) {
      return first;
    }
    return next.filledSize() > first.filledSize() ? next : first;
  }

  /** Whether a cancellation has no fill price, so its filled size cannot be trusted. */
  private static boolean unpricedCancellation(ExchangeOrder order) {
    return order.state() == OrderState.CANCELLED && order.averageFillPrice() == null;
  }

  /** Whether the copy shows contracts filled at a real price. */
  private static boolean pricedFill(ExchangeOrder order) {
    return order.filledSize() > 0
        && order.averageFillPrice() != null
        && order.averageFillPrice().signum() > 0;
  }

  /** Applies what the exchange reports about an entry order. */
  private void applyEntry(ManagedTrade trade, ExchangeOrder order, boolean expired) {
    Instant now = clock.instant();
    switch (order.state()) {
      case OPEN, PENDING -> {
        if (trade.status() != TradeStatus.WAITING_FOR_ENTRY) {
          trade =
              trade.withStatus(
                  TradeStatus.WAITING_FOR_ENTRY, "Waiting for the price to reach the entry.", now);
          trades.updateWithEvent(
              trade,
              TradeEventType.ACCEPTED,
              "Delta order %d is on the book".formatted(order.exchangeOrderId()),
              now);
          notePartialFill(trade, order, now);
        }
      }
      case FILLED -> open(trade, order, now, "Entry filled");
      case CANCELLED -> {
        if (unclear(trade, order)) {
          settleEntry(trade, order, expired);
          return;
        }
        if (order.filledSize() > 0) {
          open(trade, order, now, "Entry partly filled, rest cancelled");
        } else {
          TradeStatus end = expired ? TradeStatus.EXPIRED : TradeStatus.CANCELLED;
          String why =
              expired
                  ? "The price did not reach the entry in time, so the order was cancelled."
                  : "The entry order was cancelled on Delta before it filled.";
          trades.updateWithEvent(
              trade.withStatus(end, why, now),
              expired ? TradeEventType.EXPIRED : TradeEventType.CANCELLED,
              why,
              now);
          log.info("Trade {} {}: {}", trade.id(), end, why);
        }
      }
      default -> log.warn("Trade {}: Delta reports order state {}", trade.id(), order.state());
    }
  }

  /**
   * Whether a cancelled entry does not say how much of it filled. An unfilled size that Delta
   * leaves out reads as zero, which without a fill price looks like a full fill.
   */
  private static boolean unclear(ManagedTrade trade, ExchangeOrder order) {
    return order.size() != trade.contracts()
        || order.unfilledSize() < 0
        || order.unfilledSize() > order.size()
        || (order.unfilledSize() == 0
            && (order.averageFillPrice() == null || order.averageFillPrice().signum() <= 0));
  }

  /**
   * Ends a cancelled entry whose filled size stays unclear. The first time the pass stops here and
   * new trades wait; the next time the position says what filled, because an entry left waiting
   * would pause the account for good. Only one trade per market can be live, so the position is
   * this trade's.
   */
  private void settleEntry(ManagedTrade trade, ExchangeOrder order, boolean expired) {
    if (unclearEntries.add(trade.id())) {
      throw new IllegalStateException("Delta entry cancellation has no reliable fill quantity");
    }
    Optional<Position> position =
        exchange.getPositions().stream()
            .filter(p -> trade.symbol().equals(p.symbol()) && p.isOpen())
            .findFirst();
    long held = position.map(Position::size).orElse(0L) * trade.direction().sign();
    if (held < 0 || held > trade.contracts()) {
      throw new IllegalStateException("Position does not match the cancelled entry");
    }
    // Contracts seen filled before may have been stopped out since; the close finds them.
    long filled = Math.max(held, trade.filledContracts());
    log.warn(
        "Trade {} {}: entry cancelled without a fill size; {} of {} contracts by the position",
        trade.id(),
        trade.symbol(),
        filled,
        trade.contracts());
    BigDecimal price =
        position
            .map(Position::entryPrice)
            .filter(p -> p.signum() > 0)
            .orElse(trade.entryPrice() != null ? trade.entryPrice() : trade.plannedEntry());
    applyEntry(
        trade,
        new ExchangeOrder(
            order.exchangeOrderId(),
            trade.clientOrderId(),
            trade.symbol(),
            trade.direction().entrySide(),
            order.type(),
            trade.contracts(),
            trade.contracts() - filled,
            order.limitPrice(),
            OrderState.CANCELLED,
            order.createdAt(),
            filled > 0 ? price : null,
            order.commission(),
            false,
            null),
        expired || !clock.instant().isBefore(trade.entryExpiresAt()));
  }

  /** Marks the entry filled: the position is open and its bracket protects it. */
  private void open(ManagedTrade trade, ExchangeOrder order, Instant now, String what) {
    BigDecimal price =
        order.averageFillPrice() != null ? order.averageFillPrice() : trade.plannedEntry();
    trades.updateWithEvent(
        trade.opened(order.filledSize(), price, now),
        TradeEventType.FILLED,
        "%s: %d contracts at %s".formatted(what, order.filledSize(), price.toPlainString()),
        now);
    log.info(
        "Trade {} {} OPEN: {} contracts at {}",
        trade.id(),
        trade.symbol(),
        order.filledSize(),
        price);
  }

  /**
   * Closes a trade whose position went flat, from the order history: the exit fills (opposite side,
   * after the trade was created), their average price, the fees of entry and exit, and the reason.
   * Only one trade per instrument can be open (a discipline rule), so every exit fill since its
   * entry belongs to it.
   */
  private void close(ManagedTrade trade) {
    Instant now = clock.instant();
    List<ExchangeOrder> history =
        exchange.getOrderHistory(trade.symbol(), trade.createdAt().minus(HISTORY_SLACK));
    BigDecimal fees = BigDecimal.ZERO;
    List<ExchangeOrder> exits = new ArrayList<>();
    Instant entered = entryPlacedAt(trade, history);
    for (ExchangeOrder o : distinct(history).reversed()) {
      if (o.symbol() != null && !o.symbol().equals(trade.symbol())) {
        continue; // The query is per instrument; this guards against a wider answer.
      }
      if (Objects.equals(o.exchangeOrderId(), trade.exchangeOrderId())) {
        fees = fees.add(nz(o.commission()));
      } else if (o.side() == trade.direction().exitSide()
          && o.filledSize() > 0
          && o.averageFillPrice() != null
          && !ofEarlierTrade(o, trade, entered)) {
        exits.add(o);
      }
    }
    // The bracket's stop and target are as old as the entry, so by age they come before the parts
    // taken at target 1 and 2. The parts always came first: count them first, so each exit gets
    // its own contracts and the last one, which gives the reason, is the one that closed the trade.
    exits.sort(Comparator.comparing(o -> !TradeManager.isPartialExit(o.clientOrderId())));
    long remaining = trade.filledContracts();
    BigDecimal notional = BigDecimal.ZERO;
    long exited = 0;
    ExitReason reason = null;
    for (ExchangeOrder o : exits) {
      if (remaining <= 0) {
        break;
      }
      long qty = Math.min(remaining, o.filledSize());
      notional = notional.add(o.averageFillPrice().multiply(BigDecimal.valueOf(qty)));
      exited += qty;
      remaining -= qty;
      // R06: an order that also closed contracts beyond this trade pays only its share here.
      fees =
          fees.add(
              nz(o.commission())
                  .multiply(BigDecimal.valueOf(qty))
                  .divide(BigDecimal.valueOf(o.filledSize()), 8, RoundingMode.HALF_UP));
      reason = reasonOf(o); // The last exit closed the position.
    }
    BigDecimal exitPrice;
    String note = null;
    if (exited > 0) {
      exitPrice =
          notional.divide(BigDecimal.valueOf(exited), 8, RoundingMode.HALF_UP).stripTrailingZeros();
      if (exited < trade.filledContracts()) {
        // R06: part of the exits is missing from the page Delta returned. The result is
        // provisional: the rest is priced at the average of the exits seen, and their fees are
        // not counted.
        note =
            "Result provisional: Delta's order history showed %d of %d contracts exiting."
                .formatted(exited, trade.filledContracts());
        log.warn(
            "Trade {}: only {} of {} exit contracts in Delta's history; result provisional",
            trade.id(),
            exited,
            trade.filledContracts());
      }
    } else {
      exitPrice = prices.price(trade.symbol()).orElse(trade.entryPrice());
      note = "Exit price estimated: Delta's order history showed no exit fill.";
      reason = ExitReason.OTHER;
      log.warn(
          "Trade {}: no exit fill in Delta's history; estimating the exit at {}",
          trade.id(),
          exitPrice);
    }
    reason = managedReason(plans.find(trade.id()), reason);
    BigDecimal value =
        trade.contractValue() != null
            ? trade.contractValue()
            : exchange.getInstrument(trade.symbol()).contractValue();
    BigDecimal gross =
        exitPrice
            .subtract(trade.entryPrice())
            .multiply(BigDecimal.valueOf(trade.direction().sign()))
            .multiply(BigDecimal.valueOf(trade.filledContracts()))
            .multiply(value);
    BigDecimal pnl = gross.subtract(fees).setScale(4, RoundingMode.HALF_UP);
    trades.updateWithEvent(
        trade.closed(exitPrice, fees, pnl, reason, note, now),
        TradeEventType.CLOSED,
        "Closed (%s) at %s. Result %s after %s fees."
            .formatted(reason, exitPrice.toPlainString(), money(pnl), money(fees)),
        now);
    log.info(
        "Trade {} {} CLOSED by {} at {}: pnl {} (fees {})",
        trade.id(),
        trade.symbol(),
        reason,
        exitPrice,
        pnl,
        fees);
  }

  /**
   * When Delta received the trade's entry order, by Delta's own clock.
   *
   * @param trade the trade
   * @param history orders as Delta returned them
   * @return the entry order's creation time, or {@code null} when it is not on the page
   */
  private static Instant entryPlacedAt(ManagedTrade trade, List<ExchangeOrder> history) {
    return history.stream()
        .filter(o -> Objects.equals(o.exchangeOrderId(), trade.exchangeOrderId()))
        .map(ExchangeOrder::createdAt)
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  /**
   * Whether an exit closed the trade before this one. The history starts a minute early because the
   * two clocks differ, so when a market is taken again within that minute, the last trade's exit is
   * on the page too. Counted here, it would give this trade the other one's price, fees and reason.
   *
   * @param exit a filled order on the closing side
   * @param trade the trade being closed
   * @param entered when Delta received the trade's entry, or {@code null} when unknown
   * @return {@code true} when the order cannot belong to this trade
   */
  private static boolean ofEarlierTrade(ExchangeOrder exit, ManagedTrade trade, Instant entered) {
    if (entered != null && exit.createdAt() != null && exit.createdAt().isBefore(entered)) {
      return true;
    }
    return TradeManager.tradeOf(exit.clientOrderId())
        .filter(id -> !id.equals(trade.id()))
        .isPresent();
  }

  /**
   * Refines the reason with the trade manager's state: a close it sent carries its own reason, and
   * a stop-loss fill after it moved the stop was a break-even or trailing stop.
   *
   * @param m the trade manager's state of the trade, if it has one
   * @param fromFills the reason the exit order itself gives
   * @return the reason to record
   */
  static ExitReason managedReason(Optional<TradeManagement> m, ExitReason fromFills) {
    if (m.isEmpty()) {
      return fromFills;
    }
    if (m.get().exitReason() != null && (fromFills == ExitReason.OTHER || fromFills == null)) {
      return m.get().exitReason();
    }
    if (fromFills == ExitReason.STOP_LOSS) {
      return switch (m.get().stage()) {
        case BREAK_EVEN -> ExitReason.BREAK_EVEN;
        case TRAILING, SECURED -> ExitReason.TRAILING_STOP;
        default -> fromFills;
      };
    }
    return fromFills;
  }

  /** Works out what an exit order was. */
  static ExitReason reasonOf(ExchangeOrder o) {
    if (o.stopKind() == StopKind.STOP_LOSS) {
      return ExitReason.STOP_LOSS;
    }
    if (o.stopKind() == StopKind.TAKE_PROFIT) {
      return ExitReason.TAKE_PROFIT;
    }
    if (o.clientOrderId() != null && o.clientOrderId().startsWith("kill")) {
      return ExitReason.KILL_SWITCH;
    }
    return ExitReason.OTHER;
  }

  /**
   * Count only remaining stop contracts, once per exchange order, including split stops. Delta does
   * not document the size it reports for a bracket's stop, only that it follows the position, so a
   * stop without a size counts as covering all of it.
   */
  private static boolean covered(ManagedTrade t, long contracts, List<ExchangeOrder> orders) {
    long remaining = contracts;
    for (ExchangeOrder o : distinct(orders)) {
      if (t.matchesStop(o) && o.size() <= 0) {
        return true;
      }
      if (t.matchesStop(o) && o.unfilledSize() > 0 && o.unfilledSize() <= o.size()) {
        remaining -= o.unfilledSize();
        if (remaining <= 0) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Compares the exchange with one account's trades.
   *
   * @return the first problem in plain words, or {@code null} when they agree
   */
  String mismatch(
      UUID user,
      List<ManagedTrade> live,
      List<Position> positions,
      List<ExchangeOrder> openOrders) {
    if (live.stream().anyMatch(t -> !t.userId().equals(user))) {
      return "Legacy live trades belong to a different account. Verify ownership before trading.";
    }
    for (ExchangeOrder order : openOrders) {
      // A previous trade's stop or exit can survive a refused cancellation. Its explicit
      // trade ID takes precedence over a symbol match, even for a reduce-only order.
      Optional<Long> managedId = TradeManager.tradeOf(order.clientOrderId());
      boolean tracked =
          live.stream()
              .anyMatch(t ->
                  t.symbol().equals(order.symbol())
                      && (managedId.isEmpty() || managedId.get().equals(t.id()))
                      && (order.reduceOnly()
                          || order.stopKind() != null
                          || Long.valueOf(order.exchangeOrderId()).equals(t.exchangeOrderId())
                          || t.clientOrderId().equals(order.clientOrderId())));
      if (!tracked) {
        return "Delta shows an untracked order for " + order.symbol() + ".";
      }
    }
    for (Position p : positions) {
      boolean known = live.stream().anyMatch(t -> t.symbol().equals(p.symbol()));
      if (!known) {
        return "Delta shows a %s position the app did not open.".formatted(p.symbol());
      }
      if (p.isOpen()
          && live.stream()
              .anyMatch(t ->
                  t.symbol().equals(p.symbol()) && t.direction().exitSide() != p.closingSide())) {
        return "Delta shows a %s position in the opposite direction to the app's trade."
            .formatted(p.symbol());
      }
      for (ManagedTrade waiting : live) {
        if (waiting.status() == TradeStatus.WAITING_FOR_ENTRY
            && waiting.symbol().equals(p.symbol())
            && Math.abs(p.size()) != waiting.filledContracts()) {
          // Snapshots can straddle a fill. Pause until they agree without adopting extra exposure.
          return "Delta shows %d %s contracts, but the waiting entry has %d filled."
              .formatted(Math.abs(p.size()), p.symbol(), waiting.filledContracts());
        }
      }
    }
    for (ManagedTrade t : live) {
      if (t.userId().equals(user)
          && t.status() == TradeStatus.WAITING_FOR_ENTRY
          && t.filledContracts() > 0
          && properties.requireExchangeStop()
          && !covered(t, t.filledContracts(), openOrders)) {
        // R05: contracts already held from a partly filled entry need the same stop as an open
        // trade, even while the rest of the entry still waits.
        return "Your partly filled %s entry has %s covering all filled contracts."
            .formatted(t.symbol(), ExchangeSyncStatus.NO_STOP);
      }
      if (!t.userId().equals(user) || t.status() != TradeStatus.OPEN) {
        continue;
      }
      Optional<Position> p =
          positions.stream().filter(x -> x.symbol().equals(t.symbol())).findFirst();
      if (p.isEmpty()) {
        continue; // Closed since the read; the next pass records the close.
      }
      long expected =
          plans.find(t.id()).map(TradeManagement::openContracts).orElse(t.filledContracts());
      if (Math.abs(p.get().size()) != expected) {
        return "Delta shows %d %s contracts, but the app's trade has %d."
            .formatted(Math.abs(p.get().size()), t.symbol(), expected);
      }
      boolean stopped = covered(t, expected, openOrders);
      if (properties.requireExchangeStop() && !stopped) {
        return "Your %s trade has %s covering all open contracts.%s"
            .formatted(t.symbol(), ExchangeSyncStatus.NO_STOP, stops.trouble(t.id()));
      }
    }
    return null;
  }

  /** Stores a pass's result and logs and audits a change once. */
  private void report(UUID user, String problem, List<ManagedTrade> live) {
    if (!status.set(user, problem)) {
      return;
    }
    if (problem == null) {
      log.info("User {}: trades match Delta again; new trades may resume", user);
      return;
    }
    log.error("User {}: trades do not match Delta: {} New trades are paused.", user, problem);
    if (live != null) {
      Instant now = clock.instant();
      live.stream()
          .filter(t -> t.userId().equals(user) && t.id() != null)
          .forEach(t -> trades.appendEvent(t.id(), TradeEventType.MISMATCH, problem, now));
    }
  }

  /** Treats a missing amount as zero. */
  private static BigDecimal nz(BigDecimal value) {
    return value == null ? BigDecimal.ZERO : value;
  }

  /** Formats an amount as dollars with a sign, for example {@code -$12.34}. */
  static String money(BigDecimal amount) {
    BigDecimal v = amount.setScale(2, RoundingMode.HALF_UP);
    return (v.signum() < 0 ? "-$" : "$") + v.abs().toPlainString();
  }
}
