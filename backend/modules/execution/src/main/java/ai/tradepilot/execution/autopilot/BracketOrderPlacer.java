package ai.tradepilot.execution.autopilot;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.risk.discipline.EntryGuard;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Sends one allowed signal to the exchange as a bracket order, at once (ADR-0016, ADR-0024): a
 * limit entry at the plan's entry price with its stop-loss and take-profit attached, so the stop is
 * on the exchange from the first moment and survives a crash of this app.
 *
 * <p>Steps, each written to the trade's audit log:
 *
 * <ol>
 *   <li>save the trade first ({@code PLACING}) with a client order id derived from the discipline
 *       check, so a retry or a second listener can never send it twice;
 *   <li>last checks: an exchange key, a test exchange (unless live trading is on), and a live price
 *       that has not already passed the stop or the target;
 *   <li>size it from the real wallet balance, the risk the check allowed and the leverage cap;
 *   <li>set the order leverage to the cap, then send the order;
 *   <li>record the answer: waiting for entry, open, rejected, or unconfirmed when the answer was
 *       lost (reconciliation then looks the order up by its client order id).
 * </ol>
 *
 * <p>Nothing is retried silently: a refusal is stored and shown, and the signal is not taken.
 */
@Service
public class BracketOrderPlacer {

  private static final Logger log = LoggerFactory.getLogger(BracketOrderPlacer.class);

  private final ExchangeGateway exchange;
  private final ExchangeSyncStatus sync;
  private final TradeRepository trades;
  private final PositionSizer sizer;
  private final WalletEquity wallet;
  private final LivePriceBook prices;
  private final TradingProperties properties;
  private final Clock clock;
  private final ExchangeOwner owner;
  private final EntryGuard guard;
  private final RealMarketFrame frame;
  private final TradingCosts costs;

  /**
   * @param exchange the trading venue
   * @param trades trade store and audit log
   * @param sizer fixed-fractional position sizing
   * @param wallet wallet balance
   * @param prices newest live prices
   * @param properties live-trading switch
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   * @param guard keeps entries out while the kill switch acts (ADR-0069)
   * @param frame the real market's prices and each testnet trade's shift (ADR-0113)
   * @param costs fees and slippage counted in the size (ADR-0113)
   */
  @Autowired
  public BracketOrderPlacer(
      ExchangeGateway exchange,
      ExchangeSyncStatus sync,
      TradeRepository trades,
      PositionSizer sizer,
      WalletEquity wallet,
      LivePriceBook prices,
      TradingProperties properties,
      Clock clock,
      ExchangeOwner owner,
      EntryGuard guard,
      RealMarketFrame frame,
      TradingCosts costs) {
    this.frame = frame;
    this.costs = costs;
    this.guard = guard;
    this.owner = owner;
    this.exchange = exchange;
    this.sync = sync;
    this.trades = trades;
    this.sizer = sizer;
    this.wallet = wallet;
    this.prices = prices;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Constructor without real-market prices or costs: every price is the exchange's, and sizes count
   * the stop distance only, as before ADR-0113. For tests.
   *
   * @param exchange the trading venue
   * @param sync reconciliation state
   * @param trades trade store and audit log
   * @param sizer fixed-fractional position sizing
   * @param wallet wallet balance
   * @param prices newest live prices
   * @param properties live-trading switch
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   * @param guard keeps entries out while the kill switch acts (ADR-0069)
   */
  public BracketOrderPlacer(
      ExchangeGateway exchange,
      ExchangeSyncStatus sync,
      TradeRepository trades,
      PositionSizer sizer,
      WalletEquity wallet,
      LivePriceBook prices,
      TradingProperties properties,
      Clock clock,
      ExchangeOwner owner,
      EntryGuard guard) {
    this(
        exchange,
        sync,
        trades,
        sizer,
        wallet,
        prices,
        properties,
        clock,
        owner,
        guard,
        RealMarketFrame.exchangeOnly(prices, trades),
        TradingCosts.none());
  }

  /**
   * Builds the client order id of the trade a discipline check allowed: short (Delta takes at most
   * 32 characters), unique and the same every time for the same check.
   *
   * @param checkId the discipline check
   * @return the client order id
   */
  public static String clientOrderId(long checkId) {
    return "tp-" + checkId;
  }

  /**
   * Places the bracket order for one allowed signal and account.
   *
   * @param decision the stored decision carrying the signal
   * @param checkId the discipline check that allowed it
   * @param userId account
   * @param riskPct risk the check allowed, percent of equity
   * @param maxLeverage the account's leverage cap
   * @return the trade as it stands after the attempt, or empty when this check already had a trade
   */
  public Optional<ManagedTrade> place(
      Decision decision, long checkId, UUID userId, BigDecimal riskPct, BigDecimal maxLeverage) {
    return place(decision, checkId, userId, riskPct, maxLeverage, EntryFence.NONE);
  }

  /**
   * Places the bracket order for one allowed signal and account, checking the approval once more
   * right before sizing and sending (IR-14).
   *
   * @param decision the stored decision carrying the signal
   * @param checkId the discipline check that allowed it
   * @param userId account
   * @param riskPct risk the check allowed, percent of equity
   * @param maxLeverage the account's leverage cap
   * @param fence the final admission fence; a blocker rejects the trade with its reason
   * @return the trade as it stands after the attempt, or empty when this check already had a trade
   */
  public Optional<ManagedTrade> place(
      Decision decision,
      long checkId,
      UUID userId,
      BigDecimal riskPct,
      BigDecimal maxLeverage,
      EntryFence fence) {
    return place(decision, checkId, userId, riskPct, riskPct, null, maxLeverage, fence);
  }

  /**
   * Places the bracket order for one allowed signal and account, sized as a share of its usual size
   * while a safety mode is on (ADR-0127) or its market lost lately (ADR-0138).
   *
   * @param decision the stored decision carrying the signal
   * @param checkId the discipline check that allowed it
   * @param userId account
   * @param riskPct risk the check allowed, percent of equity
   * @param usualRiskPct risk without those cuts; equal to {@code riskPct} when there is none
   * @param cutWhy why the trade is smaller than usual, or {@code null} when it is not
   * @param maxLeverage the account's leverage cap
   * @param fence the final admission fence; a blocker rejects the trade with its reason
   * @return the trade as it stands after the attempt, or empty when this check already had a trade
   */
  public Optional<ManagedTrade> place(
      Decision decision,
      long checkId,
      UUID userId,
      BigDecimal riskPct,
      BigDecimal usualRiskPct,
      String cutWhy,
      BigDecimal maxLeverage,
      EntryFence fence) {
    if (!owner.is(userId)) {
      log.warn("Exchange placement refused for non-owner {}", userId);
      return Optional.empty();
    }
    if (!sync.readyForEntry(userId)) {
      log.warn("Waiting for clean owner reconciliation before exchange placement");
      return Optional.empty();
    }
    AtomicReference<Optional<ManagedTrade>> result = new AtomicReference<>(Optional.empty());
    boolean sent =
        guard.runIfNotKilled(
            userId,
            () ->
                result.set(
                    send(
                        decision,
                        checkId,
                        userId,
                        riskPct,
                        usualRiskPct,
                        cutWhy,
                        maxLeverage,
                        fence)));
    if (!sent) {
      log.warn(
          "Kill switch is on for user {}: entry for decision {} not sent", userId, decision.id());
    }
    return result.get();
  }

  /** Builds, stores and sends the bracket; runs under the kill gate (ADR-0069). */
  private Optional<ManagedTrade> send(
      Decision decision,
      long checkId,
      UUID userId,
      BigDecimal riskPct,
      BigDecimal usualRiskPct,
      String cutWhy,
      BigDecimal maxLeverage,
      EntryFence fence) {
    TradeSignal signal = decision.signal();
    Alignment alignment = align(decision);
    TradeLevels levels = signal.levels();
    BigDecimal shift = alignment.shift();
    Instant now = clock.instant();
    Instant expires =
        decision
            .candleOpenTime()
            .plus(decision.timeframe().duration())
            .plus(decision.timeframe().duration());
    ManagedTrade draft =
        new ManagedTrade(
            null,
            checkId,
            decision.id(),
            userId,
            decision.symbol(),
            signal.direction(),
            TradeStatus.PLACING,
            clientOrderId(checkId),
            null,
            0,
            0,
            null,
            levels.entry().add(shift),
            levels.stop().add(shift),
            levels.target3().add(shift),
            null,
            null,
            null,
            null,
            riskPct,
            null,
            null,
            null,
            null,
            expires,
            now,
            null,
            null,
            now);
    Optional<ManagedTrade> saved;
    try {
      saved = trades.insert(draft);
    } catch (DuplicateKeyException e) {
      // The database keeps one live trade per account and market (V42, ADR-0075).
      log.warn(
          "Check {}: user {} already has a live {} trade; not sending another",
          checkId,
          userId,
          decision.symbol());
      return Optional.empty();
    }
    if (saved.isEmpty()) {
      log.info("Check {} already has a trade; not sending it again", checkId);
      return Optional.empty();
    }
    if (alignment.problem() != null) {
      return Optional.of(reject(saved.get(), alignment.problem()));
    }
    if (exchange.isTestnet() && frame.enabled()) {
      // Judged on the real market from here on (ADR-0113): stops and targets keep this shift.
      frame.record(saved.get().id(), shift);
    }
    if (shift.signum() != 0) {
      trades.appendEvent(
          saved.get().id(),
          TradeEventType.PRICE_ALIGNED,
          "Plan moved by %s to the Delta testnet price (analysed on %s)."
              .formatted(
                  shift.toPlainString(),
                  alignment.fromLivePrice()
                      ? "the real market's live price"
                      : "real-market candles"),
          now);
    }
    return Optional.of(
        send(
            saved.get(),
            usualRiskPct,
            cutWhy,
            maxLeverage,
            fence,
            signal.setupType() == SetupType.RANGE_TRIAL));
  }

  /**
   * How far to move a plan made on real-market candles so it sits at the same distance from the
   * testnet's live price (ADR-0034). The testnet and the real market trade at slightly different
   * prices; entry, stop and target keep their distances in points. Only on a testnet: on the real
   * exchange the analysed and traded prices are the same market.
   *
   * @param decision the decision with the analysed close
   * @return the shift (zero when not needed) and, when the prices are too far apart, why the trade
   *     is skipped
   */
  Alignment align(Decision decision) {
    if (!properties.alignToExchangePrice() || !exchange.isTestnet()) {
      return new Alignment(BigDecimal.ZERO, null, false);
    }
    Optional<BigDecimal> live = prices.price(decision.symbol());
    // The real market's price now (ADR-0113) is the best reference; the analysed close can be
    // minutes old. Without a fresh real price, the close stands in as before.
    Optional<BigDecimal> realNow = frame.realPrice(decision.symbol());
    if (live.isEmpty() || (realNow.isEmpty() && decision.closePrice() == null)) {
      return new Alignment(BigDecimal.ZERO, null, false);
    }
    BigDecimal close = realNow.orElse(decision.closePrice());
    BigDecimal gap = live.get().subtract(close);
    BigDecimal gapPct =
        gap.abs().multiply(BigDecimal.valueOf(100)).divide(close, 4, RoundingMode.HALF_UP);
    if (gapPct.compareTo(properties.maxPriceGapPct()) > 0) {
      log.warn(
          "{}: testnet price {} is {}% from the analysed close {}; skipping",
          decision.symbol(), live.get(), gapPct, close);
      return new Alignment(
          BigDecimal.ZERO,
          "The Delta testnet price (%s) is %s%% away from the real market (%s), so the trade was skipped."
              .formatted(
                  live.get().toPlainString(),
                  gapPct.stripTrailingZeros().toPlainString(),
                  close.toPlainString()),
          false);
    }
    BigDecimal shift = gap;
    try {
      BigDecimal tick = exchange.getInstrument(decision.symbol()).tickSize();
      shift = gap.divide(tick, 0, RoundingMode.HALF_UP).multiply(tick);
    } catch (RuntimeException e) {
      log.warn(
          "{}: tick size unavailable, plan moved unrounded: {}", decision.symbol(), e.getMessage());
    }
    log.info(
        "{}: plan moved by {} to the testnet price {} (real market {})",
        decision.symbol(),
        shift,
        live.get(),
        close);
    return new Alignment(shift, null, realNow.isPresent());
  }

  /**
   * The move of a plan to the exchange's price.
   *
   * @param shift amount added to entry, stop and target
   * @param problem why the trade is skipped instead, or {@code null}
   * @param fromLivePrice {@code true} when measured against the real market's live price, {@code
   *     false} when against the analysed candle close
   */
  record Alignment(BigDecimal shift, String problem, boolean fromLivePrice) {}

  /**
   * Runs the last checks, sizes and sends the order, and records the outcome.
   *
   * @param smallest {@code true} for a strategy on trial (ADR-0146): when the risk allows a trade
   *     at all, it is one contract
   */
  private ManagedTrade send(
      ManagedTrade trade,
      BigDecimal usualRiskPct,
      String cutWhy,
      BigDecimal maxLeverage,
      EntryFence fence,
      boolean smallest) {
    Optional<String> blocker = lastCheck(trade);
    if (blocker.isEmpty()) {
      blocker = fenceBlocker(trade, fence);
    }
    if (blocker.isPresent()) {
      return reject(trade, blocker.get());
    }
    Instrument instrument;
    BigDecimal equity;
    try {
      instrument = exchange.getInstrument(trade.symbol());
      equity = wallet.forSizing();
    } catch (RuntimeException e) {
      log.error("Trade {}: could not read the instrument or wallet", trade.id(), e);
      return reject(trade, "Could not read your Delta balance, so no order was sent.");
    }
    BigDecimal freeMargin = freeMargin(trade, equity, maxLeverage);
    // Fees and the usual stop slippage come on top of the stop distance (ADR-0113), so they are
    // part of the risk the size is worked out from: a stopped-out trade loses about the plan.
    BigDecimal costPoints = costs.lossCostPoints(trade.symbol(), trade.plannedEntry());
    PositionSizer.CutSize sized =
        sizer.sizeWithCut(
            trade.plannedEntry(),
            trade.stopPrice(),
            instrument.contractValue(),
            equity,
            trade.riskPct(),
            usualRiskPct,
            maxLeverage,
            freeMargin,
            costPoints);
    PositionSize size = sized.traded();
    Instant now = clock.instant();
    boolean shrunk = smallest && size.contracts() > 1;
    trade =
        smallest && size.contracts() > 0
            ? trade.sized(
                1,
                instrument.contractValue(),
                oneContractRisk(trade, instrument.contractValue(), costPoints),
                equity,
                now)
            : trade.sized(
                size.contracts(), instrument.contractValue(), size.riskAmount(), equity, now);
    if (size.contracts() <= 0) {
      return reject(
          trade,
          size.cappedByLeverage()
              ? "Not enough free margin for one contract next to your open trades, so no order was sent."
              : "The trade is too small for your balance: one contract would risk more than"
                  + " allowed.");
    }
    try {
      exchange.setLeverage(trade.symbol(), maxLeverage);
    } catch (RuntimeException e) {
      // Not fatal: the order still sends; Delta then uses the product's current leverage.
      log.warn(
          "Trade {}: could not set leverage to {}x: {}", trade.id(), maxLeverage, e.getMessage());
    }
    // A trade judged on the real market (ADR-0113) gets its exchange stop and take-profit a little
    // further out: the app closes it at the real stop or target, and these only act as a backstop.
    boolean judged = frame.judgedOnRealMarket(trade);
    BigDecimal exchangeStop =
        judged
            ? frame.newOrderStop(trade.direction(), trade.stopPrice(), instrument.tickSize())
            : trade.stopPrice();
    BigDecimal exchangeTarget =
        judged
            ? frame.newOrderTarget(
                trade.direction(), trade.takeProfitPrice(), instrument.tickSize())
            : trade.takeProfitPrice();
    OrderRequest request =
        new OrderRequest(
            trade.symbol(),
            trade.direction().entrySide(),
            OrderType.LIMIT,
            trade.contracts(),
            trade.plannedEntry(),
            trade.clientOrderId(),
            exchangeStop,
            exchangeTarget,
            false);
    // Reconciliation cancels at this same boundary. Do not submit an already expired order.
    if (!clock.instant().isBefore(trade.entryExpiresAt())) {
      return reject(trade, "The entry expired before the order could be sent.");
    }
    trades.update(trade);
    // The wallet and leverage requests can outlast the setup. Recheck before recording SENT.
    blocker = lastCheck(trade);
    if (blocker.isPresent()) {
      return reject(trade, blocker.get());
    }
    trades.appendEvent(
        trade.id(),
        TradeEventType.SENT,
        "%s %d contracts of %s at %s, stop %s, target %s (%s%% risk of %s%s)%s%s"
            .formatted(
                trade.direction() == Direction.LONG ? "Buy" : "Sell",
                trade.contracts(),
                trade.symbol(),
                trade.plannedEntry().toPlainString(),
                trade.stopPrice().toPlainString(),
                trade.takeProfitPrice().toPlainString(),
                trade.riskPct().toPlainString(),
                equity.toPlainString(),
                costPoints.signum() > 0
                    ? ", counting about %s points of fees and slippage"
                        .formatted(costPoints.setScale(2, RoundingMode.HALF_UP).toPlainString())
                    : "",
                shrunk
                    ? ". Smallest size, because this strategy is on trial"
                    : cutNote(sized, cutWhy),
                judged
                    ? ". Stop and target are watched on the real market; Delta's own sit at %s and %s as a backstop."
                        .formatted(exchangeStop.toPlainString(), exchangeTarget.toPlainString())
                    : ""),
        now);
    ExchangeOrder order;
    try {
      order = exchange.placeOrder(request);
    } catch (ExchangeRejectedException e) {
      log.warn(
          "Trade {} refused by the exchange: {} ({})", trade.id(), e.getMessage(), e.errorCode());
      return reject(trade, "Delta refused the order (" + e.errorCode() + ").");
    } catch (RuntimeException e) {
      log.error(
          "Trade {}: no answer from the exchange; will look it up as {}",
          trade.id(),
          trade.clientOrderId(),
          e);
      ManagedTrade unconfirmed =
          trade.withStatus(
              TradeStatus.UNCONFIRMED,
              "Sent, but Delta's answer was lost. Checking the order.",
              clock.instant());
      trades.update(unconfirmed);
      trades.appendEvent(
          trade.id(), TradeEventType.UNCONFIRMED, "No answer: " + e.getMessage(), clock.instant());
      return unconfirmed;
    }
    return accepted(trade, order);
  }

  /**
   * What one contract loses at the stop, costs included (ADR-0146). Kept to a hundredth of a cent:
   * one gold contract risks a few cents, and the trial's results are measured against this.
   */
  private static BigDecimal oneContractRisk(
      ManagedTrade trade, BigDecimal contractValue, BigDecimal costPoints) {
    return trade
        .plannedEntry()
        .subtract(trade.stopPrice())
        .abs()
        .add(costPoints)
        .multiply(contractValue)
        .setScale(4, RoundingMode.HALF_UP);
  }

  /** Says in the trade's history why it is smaller than usual (ADR-0127, ADR-0138), or nothing. */
  private static String cutNote(PositionSizer.CutSize sized, String why) {
    long usual = sized.usual().contracts();
    return usual > sized.traded().contracts()
        ? ". Smaller trade: %d contracts instead of the usual %d%s"
            .formatted(sized.traded().contracts(), usual, why == null ? "" : ", because " + why)
        : "";
  }

  /** Records an accepted order: resting on the book, or already filled. */
  private ManagedTrade accepted(ManagedTrade trade, ExchangeOrder order) {
    Instant now = clock.instant();
    ManagedTrade next = trade.withExchangeOrderId(order.exchangeOrderId(), now);
    if (order.state() == OrderState.FILLED && order.averageFillPrice() != null) {
      next = next.opened(order.filledSize(), order.averageFillPrice(), now);
    } else {
      next =
          next.withStatus(
              TradeStatus.WAITING_FOR_ENTRY, "Waiting for the price to reach the entry.", now);
    }
    trades.update(next);
    trades.appendEvent(
        trade.id(),
        TradeEventType.ACCEPTED,
        "Delta order %d accepted (%s)".formatted(order.exchangeOrderId(), order.state()),
        now);
    log.info(
        "Trade {} {} {} x{} placed: order {} {}",
        trade.id(),
        trade.symbol(),
        trade.direction(),
        trade.contracts(),
        order.exchangeOrderId(),
        next.status());
    return next;
  }

  /**
   * The checks just before sending. The discipline layer already allowed the trade; these catch
   * what can change between its check and the order: the key, the venue, and the price.
   */
  private Optional<String> lastCheck(ManagedTrade trade) {
    if (!exchange.tradingConfigured()) {
      return Optional.of("No Delta API key is set up, so no order was sent.");
    }
    if (!exchange.isTestnet() && !properties.liveEnabled()) {
      return Optional.of("Real-money trading is switched off, so no order was sent.");
    }
    if (trade.id() != null
        && exchange.venue() != null
        && trades.venueOf(trade.id()) != exchange.venue()) {
      return Optional.of(
          "The Delta account was switched while this trade was being prepared, so no order was"
              + " sent.");
    }
    Optional<BigDecimal> price = prices.price(trade.symbol());
    if (price.isPresent()) {
      int sign = trade.direction().sign();
      BigDecimal p = price.get();
      if (p.subtract(trade.stopPrice()).signum() * sign <= 0) {
        return Optional.of(
            "The price (%s) already passed the stop (%s), so the trade was skipped."
                .formatted(p.toPlainString(), trade.stopPrice().toPlainString()));
      }
      if (p.subtract(trade.takeProfitPrice()).signum() * sign >= 0) {
        return Optional.of(
            "The price (%s) already reached the target (%s), so the trade was skipped."
                .formatted(p.toPlainString(), trade.takeProfitPrice().toPlainString()));
      }
    }
    return Optional.empty();
  }

  /**
   * Runs the final admission fence (IR-14). A fence that fails to run blocks the order: an approval
   * that cannot be confirmed is not sent.
   */
  private static Optional<String> fenceBlocker(ManagedTrade trade, EntryFence fence) {
    try {
      Optional<String> blocker = fence.blocker();
      blocker.ifPresent(
          b -> log.info("Trade {}: final check blocked the order: {}", trade.id(), b));
      return blocker;
    } catch (RuntimeException e) {
      log.error("Trade {}: final check failed; order not sent", trade.id(), e);
      return Optional.of("The last safety check could not run, so no order was sent.");
    }
  }

  /**
   * Balance free to back a new trade as margin (ADR-0053): the usable share of the balance ({@code
   * margin-use}, a cushion for fees and moves) minus the margin the user's other live trades
   * already hold at this leverage. Without it Delta refused a gold order with insufficient_margin
   * while a Bitcoin trade was open.
   */
  BigDecimal freeMargin(ManagedTrade trade, BigDecimal equity, BigDecimal maxLeverage) {
    BigDecimal usable = equity.multiply(properties.marginUse());
    BigDecimal held = BigDecimal.ZERO;
    for (ManagedTrade other : trades.findLive()) {
      if (!other.userId().equals(trade.userId())
          || other.id() == null
          || other.id().equals(trade.id())
          || other.contractValue() == null) {
        continue;
      }
      BigDecimal price = other.entryPrice() != null ? other.entryPrice() : other.plannedEntry();
      BigDecimal notional =
          price.multiply(other.contractValue()).multiply(BigDecimal.valueOf(other.contracts()));
      held = held.add(notional.divide(maxLeverage, 8, RoundingMode.UP));
    }
    BigDecimal free = usable.subtract(held);
    if (held.signum() > 0) {
      log.info(
          "Trade {}: {} of margin held by open trades; {} free of {} usable",
          trade.id(),
          held.setScale(2, RoundingMode.HALF_UP).toPlainString(),
          free.setScale(2, RoundingMode.HALF_UP).toPlainString(),
          usable.setScale(2, RoundingMode.HALF_UP).toPlainString());
    }
    return free;
  }

  /** Records a trade that was not placed. */
  private ManagedTrade reject(ManagedTrade trade, String why) {
    Instant now = clock.instant();
    ManagedTrade rejected = trade.withStatus(TradeStatus.REJECTED, why, now);
    trades.update(rejected);
    trades.appendEvent(trade.id(), TradeEventType.REJECTED, why, now);
    log.info("Trade {} {} not placed: {}", trade.id(), trade.symbol(), why);
    return rejected;
  }
}
