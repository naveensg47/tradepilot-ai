package ai.tradepilot.execution.manager;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.RealMarketFrame;
import ai.tradepilot.execution.autopilot.TradingCosts;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.pipeline.WeekendPrep;
import ai.tradepilot.signal.pipeline.WeekendPrepSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Runs each open real trade to its exit (ADR-0026). The stop-loss and take-profit placed with the
 * entry stay on the exchange the whole time; the manager only ever tightens the stop or closes the
 * trade earlier, which lowers risk:
 *
 * <ol>
 *   <li><b>Target 1</b> (1R): take part of the position off at market (half by default, when there
 *       are at least two contracts) and move the stop to break-even plus fees.
 *   <li><b>Trailing stop</b>: after target 1, at each 5 minute close the stop moves just under the
 *       newest swing low (above the newest swing high on a short), if that is tighter (ADR-0073);
 *       until a swing forms, and with the swing trail off, it trails a fixed number of ATRs behind
 *       the best price at each close of the signal's candle size.
 *   <li><b>Target 2</b> (ADR-0041): bank a second part of what is left (half by default, always
 *       leaving at least one contract), lock the stop at target 1 or better, and from then on trail
 *       closer (1 ATR by default) toward target 3, the take-profit waiting on the exchange.
 *   <li><b>Scalp to swing</b> (ADR-0121): when the 1 hour and 4 hour charts strongly agree at
 *       target 2, the last part of a scalp is not locked in tightly but runs on as a swing, with
 *       its stop trailing on the 1 hour chart and a further final target.
 *   <li><b>Weekend gap</b> (ADR-0120): in the last hour before a market closes for the weekend
 *       (gold only), a losing or flat trade is closed and a winner's stop is tightened.
 *   <li><b>Time stop</b>: close at market when target 1 has not come within a number of candles.
 *   <li><b>Early exit</b>: close at market when the AI's next signal on the instrument points the
 *       other way.
 *   <li><b>Close by hand</b> from the app, at any time.
 * </ol>
 *
 * <p>A trade made by a strategy adopted from the strategy lab (ADR-0031) exits the way the strategy
 * was tested instead ({@link ExitPlan#fixed()}): its stop and take-profit stay as placed, the stop
 * moves to the entry once if the strategy does that, and the trade is closed at the strategy's time
 * limit. No partial exit, trailing stop or early exit.
 *
 * <p>It works in one loop every two seconds on the newest live price (the mark price, which Delta's
 * stops trigger on). Event listeners only note candle closes and new signals; every call to the
 * exchange happens in the loop or a close by hand, under the {@link TradeLock} shared with
 * reconciliation. Every order is saved before it is sent and carries a client order id, so a lost
 * answer is looked up, never sent twice. Reconciliation still records the close itself, with the
 * fills, fees and reason.
 *
 * <p>A testnet trade is judged on the real market (ADR-0113): the price the loop works on is the
 * real market's live price moved by the gap recorded at entry ({@link RealMarketFrame}), and the
 * loop itself closes the trade at market when that price reaches the stop or the final target. The
 * exchange's own stop and take-profit sit a little further out as a backstop for when this app is
 * down. On the real account the exchange's price is the real market and nothing changes.
 */
@Service
public class TradeManager {

  private static final Logger log = LoggerFactory.getLogger(TradeManager.class);

  /** Delta's clock may differ from ours, so order history is read from a little earlier. */
  private static final Duration HISTORY_SLACK = Duration.ofMinutes(5);

  /** Client order id prefix of the partial exit at target 1. */
  public static final String PARTIAL_PREFIX = "tm1-";

  /** Client order id prefix of the second partial exit, at target 2 (ADR-0041). */
  public static final String PARTIAL2_PREFIX = "tm2-";

  /** Client order id prefix of a closing order. */
  public static final String EXIT_PREFIX = "tmx-";

  /** Client order id prefix of a stop-loss put back on the exchange (ADR-0155). */
  public static final String STOP_PREFIX = "tps-";

  /** The client order ids above: a prefix, the trade's id and, for a repeated order, the try. */
  private static final Pattern OWN_ORDER =
      Pattern.compile(
          "(?:%s|%s|%s|%s)(\\d+)(?:-\\d+)?"
              .formatted(PARTIAL_PREFIX, PARTIAL2_PREFIX, EXIT_PREFIX, STOP_PREFIX));

  private final ExchangeGateway exchange;
  private final TradeRepository trades;
  private final TradeManagementRepository plans;
  private final TradeLock lock;
  private final TradeManagerSettings settings;
  private final Clock clock;
  private final ExchangeOwner owner;
  private final RealMarketFrame realMarket;
  private final TradingCosts costs;

  /** When a market closes for the weekend, or {@code null} for no weekend prep (ADR-0120). */
  private final WeekendPrep weekendPrep;

  /** Decides whether a scalp runs on as a swing, or {@code null} for never (ADR-0121). */
  private final SwingRunnerCheck runners;

  /** The weekend each trade was already made ready for, by its market's last close. */
  private final Map<Long, Instant> weekendReady = new ConcurrentHashMap<>();

  /** Newest closed candle per instrument and candle size, applied by the loop (trailing stop). */
  private final Map<String, Candle> closedCandles = new ConcurrentHashMap<>();

  /** Newest signal per instrument, applied by the loop (early exit). */
  private final Map<String, NewSignal> newSignals = new ConcurrentHashMap<>();

  /** Newest candles of the swing trail's size per instrument, oldest first (ADR-0073). */
  private final Map<String, List<Candle>> swingCandles = new ConcurrentHashMap<>();

  /** Last candle whose close was applied to each trade, so one candle trails once. */
  private final Map<Long, Instant> trailedCandle = new ConcurrentHashMap<>();

  /**
   * @param exchange the trading venue
   * @param trades trade store and audit log
   * @param plans the manager's state per trade
   * @param prices newest live prices
   * @param lock lock shared with reconciliation
   * @param settings the rules' numbers
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   */
  public TradeManager(
      ExchangeGateway exchange,
      TradeRepository trades,
      TradeManagementRepository plans,
      LivePriceBook prices,
      TradeLock lock,
      TradeManagerSettings settings,
      Clock clock,
      ExchangeOwner owner) {
    this(
        exchange,
        trades,
        plans,
        lock,
        settings,
        clock,
        owner,
        RealMarketFrame.exchangeOnly(prices, trades),
        TradingCosts.none());
  }

  /**
   * A manager without weekend prep and scalp to swing, as before ADR-0120. For tests.
   *
   * @param exchange the trading venue
   * @param trades trade store and audit log
   * @param plans the manager's state per trade
   * @param lock lock shared with reconciliation
   * @param settings the rules' numbers
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   * @param realMarket the real market's price and each testnet trade's shift (ADR-0113)
   * @param costs fees, for the break-even stop (ADR-0113)
   */
  public TradeManager(
      ExchangeGateway exchange,
      TradeRepository trades,
      TradeManagementRepository plans,
      TradeLock lock,
      TradeManagerSettings settings,
      Clock clock,
      ExchangeOwner owner,
      RealMarketFrame realMarket,
      TradingCosts costs) {
    this(exchange, trades, plans, lock, settings, clock, owner, realMarket, costs, null, null);
  }

  /**
   * @param exchange the trading venue
   * @param trades trade store and audit log
   * @param plans the manager's state per trade
   * @param lock lock shared with reconciliation
   * @param settings the rules' numbers
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   * @param realMarket the real market's price and each testnet trade's shift (ADR-0113)
   * @param costs fees, for the break-even stop (ADR-0113)
   * @param weekendPrep when a market closes for the weekend (ADR-0120), or {@code null}
   * @param runners decides whether a scalp runs on as a swing (ADR-0121), or {@code null}
   */
  @Autowired
  public TradeManager(
      ExchangeGateway exchange,
      TradeRepository trades,
      TradeManagementRepository plans,
      TradeLock lock,
      TradeManagerSettings settings,
      Clock clock,
      ExchangeOwner owner,
      RealMarketFrame realMarket,
      TradingCosts costs,
      WeekendPrep weekendPrep,
      SwingRunnerCheck runners) {
    this.weekendPrep = weekendPrep;
    this.runners = runners;
    this.realMarket = realMarket;
    this.costs = costs;
    this.owner = owner;
    this.exchange = exchange;
    this.trades = trades;
    this.plans = plans;
    this.lock = lock;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * The trade a partial exit, closing order or put-back stop was sent for.
   *
   * @param clientOrderId an order's client order id, may be {@code null}
   * @return the trade's id, or empty when the manager did not send the order
   */
  public static Optional<Long> tradeOf(String clientOrderId) {
    return Optional.ofNullable(clientOrderId)
        .map(OWN_ORDER::matcher)
        .filter(Matcher::matches)
        .map(m -> Long.valueOf(m.group(1)));
  }

  /**
   * Whether an order took a part of a trade off at target 1 or 2, so the trade went on after it.
   *
   * @param clientOrderId an order's client order id, may be {@code null}
   * @return {@code true} for a partial exit
   */
  public static boolean isPartialExit(String clientOrderId) {
    return tradeOf(clientOrderId).isPresent()
        && (clientOrderId.startsWith(PARTIAL_PREFIX) || clientOrderId.startsWith(PARTIAL2_PREFIX));
  }

  /**
   * Notes a closed candle for the trailing stop; returns at once.
   *
   * @param event the candle close
   */
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    Candle c = event.candle();
    closedCandles.put(key(c.symbol(), c.timeframe().code()), c);
    if (settings.swingTrail()
        && c.timeframe().duration().compareTo(settings.swingFrame().duration()) >= 0) {
      // Every size from the swing trail's up: an intraday or swing trade trails under the swings of
      // its own chart (ADR-0114).
      swingCandles.compute(key(c.symbol(), c.timeframe().code()), (k, list) -> appended(list, c));
    }
  }

  /** The list with the candle added in time order (a repeated close replaces), newest kept. */
  private List<Candle> appended(List<Candle> list, Candle c) {
    List<Candle> next = new ArrayList<>(list == null ? List.of() : list);
    next.removeIf(x -> x.openTime().equals(c.openTime()));
    next.add(c);
    next.sort(Comparator.comparing(Candle::openTime));
    int extra = next.size() - settings.swingLookback();
    return List.copyOf(extra > 0 ? next.subList(extra, next.size()) : next);
  }

  /**
   * Notes a new signal for the early exit; returns at once.
   *
   * @param event the stored decision with its signal
   */
  @EventListener
  public void onSignalCreated(SignalCreatedEvent event) {
    Decision d = event.decision();
    if (d.signal() != null) {
      newSignals.put(
          d.symbol(),
          new NewSignal(
              d.signal().direction(),
              d.decidedAt(),
              d.signal().horizon() != null && d.signal().horizon().style() == TradingStyle.SCALP));
    }
  }

  /** Scheduled entry point; never throws, so the schedule keeps running. */
  @Scheduled(
      initialDelayString = "${tradepilot.trading.manager.initial-delay:15s}",
      fixedDelayString = "${tradepilot.trading.manager.every:2s}")
  public void run() {
    if (!settings.enabled()) {
      return;
    }
    try {
      manageAll();
    } catch (RuntimeException e) {
      log.error("Trade manager pass failed", e);
    }
  }

  /** One pass over every open trade. */
  public void manageAll() {
    List<ManagedTrade> open =
        trades.findLive().stream()
            .filter(t -> owner.is(t.userId()) && t.status() == TradeStatus.OPEN)
            .toList();
    if (open.isEmpty() || !exchange.tradingConfigured()) {
      return;
    }
    for (ManagedTrade t : open) {
      try {
        lock.run(() ->
            trades
                .find(t.id())
                .filter(x -> x.status() == TradeStatus.OPEN)
                .ifPresent(this::manage));
      } catch (RuntimeException e) {
        log.error("Could not manage trade {} ({})", t.id(), t.symbol(), e);
      }
    }
    newSignals
        .entrySet()
        .removeIf(e -> open.stream().noneMatch(t -> t.symbol().equals(e.getKey())));
    List<Long> openIds = open.stream().map(ManagedTrade::id).toList();
    realMarket.retain(openIds);
    weekendReady.keySet().retainAll(openIds);
  }

  /**
   * Cancels a waiting entry and makes sure nothing of it filled just before. Delta's answer is
   * looked up once when it does not say so clearly.
   *
   * @throws IllegalStateException when a part had filled, or nobody can tell
   */
  private void cancelWaitingEntry(ManagedTrade t) {
    ExchangeOrder order = exchange.cancelOrder(t.symbol(), t.exchangeOrderId());
    if (!tellsFinalSize(t, order)) {
      order = exchange.findOrder(t.clientOrderId()).orElse(null);
    }
    if (!tellsFinalSize(t, order)) {
      throw new IllegalStateException(
          "Delta did not confirm that the entry was cancelled. Look at the trade again in half a"
              + " minute.");
    }
    if (order.filledSize() > 0) {
      log.info(
          "Trade {} {}: {} of {} contracts filled before the cancel",
          t.id(),
          t.symbol(),
          order.filledSize(),
          order.size());
      throw new IllegalStateException(
          "The entry had already filled, in part or in full. It shows as an open trade within half"
              + " a minute; close it then.");
    }
  }

  /**
   * Whether an order is over and says how much of it filled. An unfilled size that Delta leaves out
   * reads as zero, so a full fill only counts with its price.
   */
  private static boolean tellsFinalSize(ManagedTrade t, ExchangeOrder o) {
    return o != null
        && o.exchangeOrderId() == t.exchangeOrderId()
        && (o.symbol() == null || t.symbol().equals(o.symbol()))
        && terminal(o)
        && o.size() > 0
        && o.unfilledSize() >= 0
        && o.unfilledSize() <= o.size()
        && (o.unfilledSize() > 0 || o.averageFillPrice() != null);
  }

  /**
   * Closes a trade by hand: an open position at market, a waiting entry by cancelling it. Always
   * allowed, because it lowers risk.
   *
   * @param userId account asking
   * @param tradeId the trade
   * @return what was done, in plain words
   * @throws NoSuchElementException when the trade does not exist or belongs to another account
   * @throws IllegalStateException when the trade is not open or waiting for its entry
   */
  public String closeByHand(UUID userId, long tradeId) {
    return lock.call(() -> {
      ManagedTrade t =
          trades
              .find(tradeId)
              .filter(x -> owner.is(userId) && x.userId().equals(userId))
              .orElseThrow(() -> new NoSuchElementException("No such trade"));
      Instant now = clock.instant();
      if (t.status() == TradeStatus.WAITING_FOR_ENTRY && t.exchangeOrderId() != null) {
        cancelWaitingEntry(t);
        trades.appendEvent(t.id(), TradeEventType.CANCELLED, "Entry order cancelled by hand.", now);
        log.info("Trade {} {}: waiting entry cancelled by hand", t.id(), t.symbol());
        return "The entry order was cancelled.";
      }
      if (t.status() != TradeStatus.OPEN) {
        throw new IllegalStateException("Only an open trade or a waiting entry can be closed.");
      }
      TradeManagement m = planFor(t);
      if (m.stage() == ManagementStage.EXITING && m.hasPending()) {
        return "The trade is already being closed.";
      }
      if (settings.maxExitAttempts() <= 0) {
        throw new IllegalStateException("Closing attempts are disabled.");
      }
      sendExit(t, m, ExitReason.MANUAL, "Closed by hand.");
      return "A market order to close the trade was sent to Delta.";
    });
  }

  /**
   * Ends the sideways trial's trade on a market, so another trade can start there (ADR-0173): an
   * open position is closed at market, a waiting entry is cancelled. Any other trade is left alone.
   * Safe to repeat: a close that is already under way is not sent again; the usual loop retries a
   * refused one.
   *
   * @param userId the account that wants the market
   * @param symbol the market
   * @return {@code true} when a trial trade held the market and is now being ended
   */
  boolean endTrialTrade(UUID userId, String symbol) {
    return lock.call(() -> {
      Optional<ManagedTrade> held =
          trades.findLive().stream()
              .filter(t -> t.symbol().equals(symbol) && t.userId().equals(userId))
              .filter(t -> owner.is(userId) && isTrial(t))
              .findFirst();
      if (held.isEmpty()) {
        return false;
      }
      ManagedTrade t = held.get();
      if (t.status() == TradeStatus.WAITING_FOR_ENTRY && t.exchangeOrderId() != null) {
        cancelWaitingEntry(t);
        trades.appendEvent(
            t.id(),
            TradeEventType.CANCELLED,
            "Entry order cancelled: another trade is ready on this market.",
            clock.instant());
        log.info("Trade {} {}: waiting trial entry cancelled to make room", t.id(), symbol);
        return true;
      }
      if (t.status() != TradeStatus.OPEN) {
        return false;
      }
      TradeManagement m = planFor(t);
      if (m.exitAttempts() >= settings.maxExitAttempts()) {
        return false;
      }
      if (m.stage() != ManagementStage.EXITING && !m.hasPending()) {
        exit(t, m, ExitReason.MADE_WAY, "Another trade is ready on this market.");
      }
      return true;
    });
  }

  /** Whether a trade belongs to the sideways trial (ADR-0146). */
  private boolean isTrial(ManagedTrade t) {
    return plans
        .seed(t.decisionId())
        .filter(s -> s.fixedRulePlan() == ExitPlan.RANGE_TRIAL)
        .isPresent();
  }

  /**
   * Closes a trade whose stop-loss is missing on the exchange while the price is already past it
   * (ADR-0155): a new stop would trigger at once, so this does what the missing stop would have
   * done. The caller holds the {@link TradeLock}.
   *
   * @param t the open trade
   * @param why what happened, in plain words
   * @return {@code false} when closing it was already given up
   */
  boolean closeWithoutStop(ManagedTrade t, String why) {
    TradeManagement m = planFor(t);
    if (m.exitAttempts() >= settings.maxExitAttempts()) {
      return false;
    }
    exit(t, m, stopReason(m), why);
    return true;
  }

  /** Why a trade closes when the price reaches its stop: depends on where the stop was moved. */
  private static ExitReason stopReason(TradeManagement m) {
    return switch (m.stage()) {
      case BREAK_EVEN -> ExitReason.BREAK_EVEN;
      case TRAILING, SECURED -> ExitReason.TRAILING_STOP;
      default -> ExitReason.STOP_LOSS;
    };
  }

  /** Applies the rules to one open trade. */
  void manage(ManagedTrade t) {
    TradeManagement m = planFor(t);
    if (m.hasPending()) {
      resolvePending(t, m);
      return;
    }
    if (m.stage() == ManagementStage.EXITING) {
      exit(t, m, m.exitReason(), "Trying again to close the trade.");
      return;
    }
    Optional<BigDecimal> live = realMarket.priceFor(t);
    if (live.isEmpty()) {
      // Fixed plans expire by time alone. Standard plans need a quote to check target 1 first.
      if (m.plan().fixed() && timeStopReached(m, clock.instant())) {
        exit(t, m, ExitReason.TIME_STOP, "The strategy's time limit was reached.");
      }
      return;
    }
    BigDecimal price = live.get();
    Instant now = clock.instant();
    Direction dir = t.direction();
    BigDecimal best = StopRules.better(dir, m.bestPrice(), price);
    if (best.compareTo(m.bestPrice()) != 0) {
      m = m.withBest(best, now);
      plans.save(m);
    }
    if (realMarket.judgedOnRealMarket(t) && exitOnRealMarket(t, m, price)) {
      return;
    }
    if (weekendPrep != null
        && m.plan() != ExitPlan.MULTI_DAY
        && prepareForWeekend(t, m, price, now)) {
      return;
    }
    if (m.plan().fixed()) {
      manageFixed(t, m, price, now);
      return;
    }
    NewSignal signal = newSignals.get(t.symbol());
    if (signal != null
        && signal.direction() != dir
        && t.openedAt() != null
        && signal.at().isAfter(t.openedAt())
        && !(m.runner() && signal.scalp())) {
      newSignals.remove(t.symbol());
      exit(t, m, ExitReason.EARLY_EXIT, "The AI now sees a setup in the other direction.");
      return;
    }
    if (!m.target1Reached()) {
      if (StopRules.reached(dir, price, m.target1())) {
        onTarget1(t, m, price, now);
      } else if (timeStopReached(m, now)) {
        exit(
            t,
            m,
            ExitReason.TIME_STOP,
            "Target 1 was not reached within %d candles.".formatted(settings.timeStopBars()));
      }
      return;
    }
    if (m.stage() == ManagementStage.INITIAL) {
      // Target 1 came, but the stop could not move yet (too close to the price, or refused).
      moveToBreakEven(t, m, price);
      return;
    }
    if (m.hasTarget2() && !m.target2Reached()) {
      if (StopRules.reached(dir, price, m.target2())) {
        onTarget2(t, m, price, now);
        return;
      }
    } else if (m.target2Reached() && m.stage() != ManagementStage.SECURED) {
      // Target 2 came, but the stop could not be locked yet (too close to the price, or refused).
      lockProfit(t, m, price);
      return;
    }
    trail(t, m, price);
  }

  /**
   * The stop and final target of a trade judged on the real market (ADR-0113): when the real
   * market, moved by the trade's shift, reaches either, the trade is closed at market here. The
   * exchange's own orders sit further out and only act as a backstop.
   *
   * @return {@code true} when a close was sent
   */
  private boolean exitOnRealMarket(ManagedTrade t, TradeManagement m, BigDecimal price) {
    Direction dir = t.direction();
    if (price.subtract(m.stopNow()).signum() * dir.sign() <= 0) {
      exit(
          t,
          m,
          stopReason(m),
          "The real market reached the stop %s (at %s)."
              .formatted(m.stopNow().toPlainString(), price.toPlainString()));
      return true;
    }
    BigDecimal finalTarget = m.runner() ? m.runnerTarget() : t.takeProfitPrice();
    if (StopRules.reached(dir, price, finalTarget)) {
      exit(
          t,
          m,
          ExitReason.TAKE_PROFIT,
          "The real market reached the final target %s (at %s)."
              .formatted(finalTarget.toPlainString(), price.toPlainString()));
      return true;
    }
    return false;
  }

  /**
   * Gets a trade ready for the weekend gap (ADR-0120), once per weekend, in the last hour before
   * its market closes. The real gold market shuts from Friday to Sunday evening and can open far
   * away, past any stop. A trade that is losing or flat then is closed; a winner stays open with a
   * stop that keeps part of its profit. This is the only rule that closes a trade because of the
   * clock (ADR-0116), and it never touches a market that trades through the weekend.
   *
   * @return {@code true} when a close or a new stop was sent and this pass is done
   */
  private boolean prepareForWeekend(
      ManagedTrade t, TradeManagement m, BigDecimal price, Instant now) {
    Optional<WeekendPrep.Weekend> weekend = weekendPrep.preparing(t.symbol(), now);
    if (weekend.isEmpty() || weekend.get().close().equals(weekendReady.get(t.id()))) {
      return false;
    }
    Direction dir = t.direction();
    BigDecimal sign = BigDecimal.valueOf(dir.sign());
    BigDecimal entry = t.entryPrice() != null ? t.entryPrice() : t.plannedEntry();
    BigDecimal profit = price.subtract(entry).multiply(sign);
    BigDecimal fees = costs.feePoints(t.symbol(), entry);
    BigDecimal risk = entry.subtract(t.stopPrice()).abs();
    WeekendPrepSettings numbers = weekendPrep.settings();
    if (profit.compareTo(fees.max(risk.multiply(numbers.winnerFromR()))) < 0) {
      weekendReady.put(t.id(), weekend.get().close());
      exit(
          t,
          m,
          ExitReason.WEEKEND_CLOSE,
          "The market closes for the weekend soon and this trade is %s; it could open far away."
              .formatted(profit.signum() < 0 ? "losing" : "flat"));
      return true;
    }
    BigDecimal tick = tick(t.symbol());
    BigDecimal stop =
        StopRules.better(
            dir,
            StopRules.breakEven(dir, entry, BigDecimal.ZERO, fees, tick),
            StopRules.toTick(
                entry.add(profit.multiply(numbers.keepShare()).multiply(sign)),
                tick,
                dir == Direction.LONG ? RoundingMode.FLOOR : RoundingMode.CEILING));
    if (!StopRules.tightens(dir, m.stopNow(), stop, tick)) {
      weekendReady.put(t.id(), weekend.get().close());
      log.info(
          "Trade {} {}: stop {} is tight enough for the weekend", t.id(), t.symbol(), m.stopNow());
      return false;
    }
    if (!StopRules.safeDistance(dir, price, stop, minGap(m))) {
      log.debug("Trade {}: price {} too close to weekend stop {}; waiting", t.id(), price, stop);
      return false;
    }
    // From here on the stop sits in profit, so a fill is a trailing stop, not a stop-loss.
    ManagementStage stage =
        m.stage() == ManagementStage.SECURED ? ManagementStage.SECURED : ManagementStage.TRAILING;
    if (!moveStop(t, m, stop, stage, "Stop tightened for the weekend")) {
      return false;
    }
    weekendReady.put(t.id(), weekend.get().close());
    return true;
  }

  /**
   * An adopted strategy's exits (ADR-0031): the time limit counts from the entry whatever the price
   * did, and the stop moves to the exact entry once the break-even trigger is reached, as in the
   * strategy search's replay.
   */
  private void manageFixed(ManagedTrade t, TradeManagement m, BigDecimal price, Instant now) {
    if (timeStopReached(m, now)) {
      exit(t, m, ExitReason.TIME_STOP, "The strategy's time limit was reached.");
      return;
    }
    if (m.plan() != ExitPlan.FIXED_BREAK_EVEN || m.stage() != ManagementStage.INITIAL) {
      return;
    }
    if (!m.target1Reached()) {
      if (!StopRules.reached(t.direction(), price, m.target1())) {
        return;
      }
      m = m.withTarget1Hit(now);
      plans.save(m);
      log.info(
          "Trade {} {}: break-even trigger {} reached at {}",
          t.id(),
          t.symbol(),
          m.target1(),
          price);
    }
    BigDecimal tick = tick(t.symbol());
    BigDecimal entry = t.entryPrice() != null ? t.entryPrice() : t.plannedEntry();
    BigDecimal stop = StopRules.breakEven(t.direction(), entry, BigDecimal.ZERO, tick);
    if (!StopRules.tightens(t.direction(), m.stopNow(), stop, tick)) {
      plans.save(m.withStage(ManagementStage.BREAK_EVEN, now));
      return;
    }
    if (!StopRules.safeDistance(t.direction(), price, stop, minGap(m))) {
      log.debug("Trade {}: price {} too close to the entry {}; waiting", t.id(), price, stop);
      return;
    }
    moveStop(t, m, stop, ManagementStage.BREAK_EVEN, "Strategy moved the stop to the entry");
  }

  /** Target 1 reached: partial exit, then the stop to break-even. */
  private void onTarget1(ManagedTrade t, TradeManagement m, BigDecimal price, Instant now) {
    m = m.withTarget1Hit(now);
    plans.save(m);
    if (StopRules.reached(t.direction(), m.target1(), t.takeProfitPrice())) {
      // Target 1 is the final target: the take-profit closes the whole trade, so a partial exit
      // would race it and be refused (trade 49 on 2026-12-21, no_position_for_reduce_only).
      trades.appendEvent(
          t.id(),
          TradeEventType.PARTIAL_EXIT,
          "Target 1 (%s) is also the final target, so the whole trade closes there."
              .formatted(m.target1().toPlainString()),
          now);
      log.info(
          "Trade {} {}: target 1 {} is the final target; no partial exit",
          t.id(),
          t.symbol(),
          m.target1());
      return;
    }
    trades.appendEvent(
        t.id(),
        TradeEventType.PARTIAL_EXIT,
        "Target 1 (%s) reached at %s."
            .formatted(m.target1().toPlainString(), price.toPlainString()),
        now);
    log.info("Trade {} {}: target 1 {} reached at {}", t.id(), t.symbol(), m.target1(), price);
    long take =
        BigDecimal.valueOf(m.openContracts())
            .multiply(settings.partialFraction())
            .setScale(0, RoundingMode.FLOOR)
            .longValue();
    if (take >= 1 && take < m.openContracts()) {
      m = partial(t, m, take, PendingKind.PARTIAL);
      if (m.hasPending()) {
        return; // The answer was lost; the stop moves once it is known.
      }
    }
    moveToBreakEven(t, m, price);
  }

  /**
   * Target 2 reached (ADR-0041): banks a second part of what is left, then locks the stop at target
   * 1 or better. At least one contract always stays open for target 3.
   */
  private void onTarget2(ManagedTrade t, TradeManagement m, BigDecimal price, Instant now) {
    m = m.withTarget2Hit(now);
    plans.save(m);
    trades.appendEvent(
        t.id(),
        TradeEventType.PARTIAL_EXIT,
        "Target 2 (%s) reached at %s."
            .formatted(m.target2().toPlainString(), price.toPlainString()),
        now);
    log.info("Trade {} {}: target 2 {} reached at {}", t.id(), t.symbol(), m.target2(), price);
    long take =
        BigDecimal.valueOf(m.openContracts())
            .multiply(settings.target2Fraction())
            .setScale(0, RoundingMode.FLOOR)
            .longValue();
    if (take >= 1 && take < m.openContracts()) {
      m = partial(t, m, take, PendingKind.PARTIAL2);
      if (m.hasPending()) {
        return; // The answer was lost; the stop is locked once it is known.
      }
    }
    lockProfit(t, m, price);
  }

  /**
   * After target 2: moves the stop to the tighter of target 1 and a close trail behind the best
   * price, so the rest of the trade can no longer give back the first target's points.
   */
  private void lockProfit(ManagedTrade t, TradeManagement m, BigDecimal price) {
    if (runAsSwing(t, m, price)) {
      return;
    }
    Direction dir = t.direction();
    BigDecimal tick = tick(t.symbol());
    BigDecimal lock =
        StopRules.toTick(
            m.target1(), tick, dir == Direction.LONG ? RoundingMode.FLOOR : RoundingMode.CEILING);
    BigDecimal close =
        StopRules.trailing(dir, m.bestPrice(), m.atr(), settings.securedTrailAtrMultiple(), tick);
    BigDecimal stop = StopRules.better(dir, lock, close);
    if (!StopRules.safeDistance(dir, price, stop, minGap(m))) {
      stop = lock;
    }
    if (!StopRules.tightens(dir, m.stopNow(), stop, tick)) {
      plans.save(m.withStage(ManagementStage.SECURED, clock.instant()));
      return;
    }
    if (!StopRules.safeDistance(dir, price, stop, minGap(m))) {
      log.debug("Trade {}: price {} too close to the locked stop {}; waiting", t.id(), price, stop);
      return;
    }
    moveStop(t, m, stop, ManagementStage.SECURED, "Target 2: stop locked in profit");
  }

  /**
   * Lets the last part of a scalp run on as a swing (ADR-0121) when the 1 hour and 4 hour charts
   * strongly agree: the take-profit on the exchange moves further out, the trade is managed on the
   * 1 hour chart from now on, and the stop stays where it is (at break-even or better) instead of
   * being pulled up to target 1. Only when parts were already banked, so what runs on is the rest
   * of a trade that has paid. When the exchange will not move the take-profit, nothing changes and
   * the scalp keeps its own plan.
   *
   * @return {@code true} when the trade is a swing now
   */
  private boolean runAsSwing(ManagedTrade t, TradeManagement m, BigDecimal price) {
    Direction dir = t.direction();
    if (runners == null
        || m.partialContracts() <= 0
        || m.timeframe().duration().compareTo(Timeframe.M5.duration()) > 0
        || m.stopNow().subtract(t.entryPrice()).signum() * dir.sign() <= 0) {
      return false;
    }
    Instant now = clock.instant();
    Optional<SwingRunnerCheck.Runner> found = runners.check(t.symbol(), dir, now);
    if (found.isEmpty()) {
      return false;
    }
    SwingRunnerCheck.Runner runner = found.get();
    BigDecimal tick = tick(t.symbol());
    BigDecimal target =
        StopRules.better(
            dir,
            t.takeProfitPrice(),
            StopRules.toTick(
                price.add(runner.targetDistance().multiply(BigDecimal.valueOf(dir.sign()))),
                tick,
                dir == Direction.LONG ? RoundingMode.FLOOR : RoundingMode.CEILING));
    if (!moveTakeProfit(t, target, tick)) {
      return false;
    }
    plans.save(m.asRunner(SwingRunnerCheck.FRAME, runner.atr(), target, now));
    trailedCandle.remove(t.id());
    trades.appendEvent(
        t.id(),
        TradeEventType.SWING_RUNNER,
        "The bigger charts agree (%s), so the last %d contracts run on as a swing: stop stays at %s and trails on the 1h chart, final target %s."
            .formatted(
                runner.why(),
                m.openContracts(),
                m.stopNow().toPlainString(),
                target.toPlainString()),
        now);
    log.info(
        "Trade {} {}: scalp runs on as a swing ({}), final target {} -> {}",
        t.id(),
        t.symbol(),
        runner.why(),
        t.takeProfitPrice(),
        target);
    return true;
  }

  /**
   * Moves the take-profit on the exchange further out.
   *
   * @return {@code false} when there is none to move or the exchange refused
   */
  private boolean moveTakeProfit(ManagedTrade t, BigDecimal target, BigDecimal tick) {
    Optional<ExchangeOrder> order =
        exchange.getOpenOrders().stream()
            .filter(o -> t.symbol().equals(o.symbol()) && o.stopKind() == StopKind.TAKE_PROFIT)
            .findFirst();
    if (order.isEmpty()) {
      log.warn("Trade {} {}: no take-profit order on Delta to move", t.id(), t.symbol());
      return false;
    }
    BigDecimal onExchange =
        realMarket.judgedOnRealMarket(t)
            ? realMarket.newOrderTarget(t.direction(), target, tick)
            : target;
    try {
      exchange.editStopPrice(t.symbol(), order.get().exchangeOrderId(), onExchange);
      return true;
    } catch (ExchangeRejectedException e) {
      log.warn(
          "Trade {}: Delta refused to move the take-profit to {}: {} ({}); it stays a scalp",
          t.id(),
          target,
          e.getMessage(),
          e.errorCode());
      return false;
    }
  }

  /** Sends a partial exit at market; returns the state after the answer. */
  private TradeManagement partial(ManagedTrade t, TradeManagement m, long take, PendingKind kind) {
    String cid = (kind == PendingKind.PARTIAL2 ? PARTIAL2_PREFIX : PARTIAL_PREFIX) + t.id();
    Instant now = clock.instant();
    m = m.withPending(cid, kind, now);
    plans.save(m);
    try {
      ExchangeOrder order = exchange.placeOrder(closingOrder(t, take, cid));
      if (confirmedPartial(order) && order.filledSize() > 0) {
        return applyPartial(t, m, order);
      }
      log.info("Trade {}: partial exit {} awaiting final fill", t.id(), cid);
      return m;
    } catch (ExchangeRejectedException e) {
      log.warn("Trade {}: partial exit refused: {} ({})", t.id(), e.getMessage(), e.errorCode());
      trades.appendEvent(
          t.id(),
          TradeEventType.PARTIAL_EXIT,
          "Delta refused the partial exit (%s); the whole position stays open."
              .formatted(e.errorCode()),
          clock.instant());
      m = m.withoutPending(clock.instant());
      plans.save(m);
      return m;
    } catch (RuntimeException e) {
      log.error("Trade {}: no answer to partial exit {}; will look it up", t.id(), cid, e);
      return m;
    }
  }

  /** Records a filled partial exit (at target 1 or target 2, from the order still pending). */
  private TradeManagement applyPartial(ManagedTrade t, TradeManagement m, ExchangeOrder order) {
    String target = m.pendingKind() == PendingKind.PARTIAL2 ? "Target 2" : "Target 1";
    Instant now = clock.instant();
    long filled = order.filledSize();
    m = m.withPartial(filled, now);
    plans.save(m);
    String at =
        order.averageFillPrice() == null ? "market" : order.averageFillPrice().toPlainString();
    trades.appendEvent(
        t.id(),
        TradeEventType.PARTIAL_EXIT,
        "%s: took %d of %d contracts off at %s; %d stay open."
            .formatted(target, filled, filled + m.openContracts(), at, m.openContracts()),
        now);
    log.info("Trade {} {}: partial exit {} contracts at {}", t.id(), t.symbol(), filled, at);
    return m;
  }

  /** Moves the stop to break-even plus fees when it is safe to. */
  private void moveToBreakEven(ManagedTrade t, TradeManagement m, BigDecimal price) {
    BigDecimal tick = tick(t.symbol());
    BigDecimal entry = t.entryPrice() != null ? t.entryPrice() : t.plannedEntry();
    // The buffer past the entry pays at least the round-trip fees (ADR-0113), so a break-even exit
    // does not lose money: on Bitcoin the fees (about 0.12%) are more than the 0.1% default buffer.
    BigDecimal stop =
        StopRules.breakEven(
            t.direction(),
            entry,
            settings.breakEvenBufferPct(),
            costs.feePoints(t.symbol(), entry),
            tick);
    if (!StopRules.tightens(t.direction(), m.stopNow(), stop, tick)) {
      plans.save(m.withStage(ManagementStage.BREAK_EVEN, clock.instant()));
      return;
    }
    if (!StopRules.safeDistance(t.direction(), price, stop, minGap(m))) {
      log.debug("Trade {}: price {} too close to break-even {}; waiting", t.id(), price, stop);
      return;
    }
    moveStop(t, m, stop, ManagementStage.BREAK_EVEN, "Stop moved to break-even");
  }

  /**
   * At a new candle close, trails the stop if that tightens it: under the newest swing of the swing
   * trail's candles (ADR-0073), else a fixed number of ATRs behind the best price. After target 2
   * the tighter of the swing stop and the close ATR trail is used.
   */
  private void trail(ManagedTrade t, TradeManagement m, BigDecimal price) {
    boolean swingMode = settings.swingTrail();
    // A trade planned on a bigger chart (intraday 15m, swing 1h, ADR-0114) trails under that
    // chart's
    // swings; 5 minute swings would take it out on the first pullback.
    Timeframe frame = swingMode ? bigger(settings.swingFrame(), m.timeframe()) : m.timeframe();
    Candle candle = closedCandles.get(key(t.symbol(), frame.code()));
    if (candle == null
        || t.openedAt() == null
        || candle
            .openTime()
            .plus(frame.duration())
            .isBefore(m.runner() ? m.runnerSince() : t.openedAt())
        || candle.openTime().equals(trailedCandle.get(t.id()))) {
      return;
    }
    Direction dir = t.direction();
    // Candles are the real market's; a trade judged on it moves them by its shift (ADR-0113).
    BigDecimal extreme =
        realMarket.toExchange(t, dir == Direction.LONG ? candle.high() : candle.low());
    BigDecimal best = StopRules.better(dir, m.bestPrice(), extreme);
    if (best.compareTo(m.bestPrice()) != 0) {
      m = m.withBest(best, clock.instant());
      plans.save(m);
    }
    BigDecimal tick = tick(t.symbol());
    // After target 2 the stop trails close, except for a scalp that runs on as a swing: that one
    // keeps the wide trail of its 1 hour chart (ADR-0121).
    boolean secured = m.target2Reached() && !m.runner();
    BigDecimal multiple =
        secured ? settings.securedTrailAtrMultiple() : settings.trailAtrMultiple();
    BigDecimal atrStop = StopRules.trailing(dir, best, m.atr(), multiple, tick);
    BigDecimal swingStop =
        swingMode
            ? StopRules.swingStop(
                dir,
                swingCandles.getOrDefault(key(t.symbol(), frame.code()), List.of()),
                settings.swingStrength(),
                m.atr().multiply(settings.swingBufferAtr()),
                tick)
            : null;
    if (swingStop != null) {
      swingStop = realMarket.toExchange(t, swingStop);
    }
    BigDecimal stop;
    String what;
    if (swingStop == null) {
      stop = atrStop;
      what = "Trailing stop moved";
    } else {
      stop = secured ? StopRules.better(dir, swingStop, atrStop) : swingStop;
      what =
          stop.equals(swingStop)
              ? "Stop moved %s the last %s swing %s"
                  .formatted(
                      dir == Direction.LONG ? "under" : "above",
                      frame.code(),
                      dir == Direction.LONG ? "low" : "high")
              : "Trailing stop moved";
    }
    if (!StopRules.tightens(dir, m.stopNow(), stop, tick)) {
      log.debug("Trade {}: trailing stop {} does not tighten {}", t.id(), stop, m.stopNow());
    } else if (!StopRules.safeDistance(dir, price, stop, minGap(m))) {
      log.debug("Trade {}: trailing stop {} too close to price {}", t.id(), stop, price);
    } else if (!moveStop(
        t,
        m,
        stop,
        m.target2Reached() ? ManagementStage.SECURED : ManagementStage.TRAILING,
        what)) {
      // Recheck safety and retry on the next pass if the venue could not move the stop.
      return;
    }
    trailedCandle.put(t.id(), candle.openTime());
  }

  /** The longer of two candle sizes. */
  private static Timeframe bigger(Timeframe a, Timeframe b) {
    return a.duration().compareTo(b.duration()) >= 0 ? a : b;
  }

  /** Moves the stop-loss order on the exchange and records it. */
  private boolean moveStop(
      ManagedTrade t, TradeManagement m, BigDecimal stop, ManagementStage stage, String what) {
    var stopIds =
        exchange.getOpenOrders().stream()
            .filter(t::matchesStop)
            .map(ExchangeOrder::exchangeOrderId)
            .distinct()
            .toList();
    if (stopIds.isEmpty()) {
      log.warn("Trade {} {}: no stop-loss order on Delta to move", t.id(), t.symbol());
      return false;
    }
    // A trade judged on the real market keeps Delta's stop a little further out (ADR-0113); the
    // stop the loop watches is the one recorded below.
    BigDecimal onExchange = realMarket.exchangeStop(t, stop, tick(t.symbol()));
    // One stop's trouble must not keep the others at the old price.
    boolean moved = false;
    RuntimeException unanswered = null;
    for (long id : stopIds) {
      try {
        exchange.editStopPrice(t.symbol(), id, onExchange);
        moved = true;
      } catch (ExchangeRejectedException e) {
        log.warn(
            "Trade {}: Delta refused to move stop {} to {}: {} ({})",
            t.id(),
            id,
            stop,
            e.getMessage(),
            e.errorCode());
      } catch (RuntimeException e) {
        unanswered = e;
      }
    }
    if (unanswered != null) {
      throw unanswered; // Not recorded, so the next pass tries again.
    }
    if (!moved) {
      return false;
    }
    Instant now = clock.instant();
    plans.save(m.withStop(stop, stage, now));
    trades.appendEvent(
        t.id(),
        TradeEventType.STOP_MOVED,
        "%s: %s to %s.".formatted(what, m.stopNow().toPlainString(), stop.toPlainString()),
        now);
    log.info("Trade {} {}: {} {} -> {}", t.id(), t.symbol(), what, m.stopNow(), stop);
    return true;
  }

  /** Closes the remaining position at market. Saved first, so a lost answer is looked up. */
  private void exit(ManagedTrade t, TradeManagement m, ExitReason reason, String why) {
    // Keep a lifetime sequence for Delta IDs. Only an explicit manual close can
    // start another batch after the configured number of attempts.
    int limit = settings.maxExitAttempts();
    boolean manualRetry = reason == ExitReason.MANUAL && m.stage() == ManagementStage.EXITING;
    if (limit <= 0
        || (m.exitAttempts() >= limit && (!manualRetry || m.exitAttempts() % limit == 0))) {
      giveUpExit(t, m);
      return;
    }
    sendExit(t, m, reason, why);
  }

  private void sendExit(ManagedTrade t, TradeManagement m, ExitReason reason, String why) {
    Instant now = clock.instant();
    m = m.exiting(reason, now);
    String cid = EXIT_PREFIX + t.id() + (m.exitAttempts() > 1 ? "-" + m.exitAttempts() : "");
    m = m.withPending(cid, PendingKind.EXIT, now);
    plans.save(m);
    trades.appendEvent(
        t.id(),
        TradeEventType.EXIT_SENT,
        "%s Closing %d contracts at market.".formatted(why, m.openContracts()),
        now);
    log.info("Trade {} {}: closing at market ({}): {}", t.id(), t.symbol(), reason, why);
    try {
      ExchangeOrder order = exchange.placeOrder(closingOrder(t, m.openContracts(), cid));
      if (order.state() == OrderState.CANCELLED) {
        cancelledClose(t, m, order);
      }
      // A filled order stays pending until reconciliation sees the position flat;
      // until then the manager leaves the trade alone, so a close is never sent twice.
      log.info("Trade {}: closing order {} {}", t.id(), cid, order.state());
    } catch (ExchangeRejectedException e) {
      log.warn("Trade {}: closing order refused: {} ({})", t.id(), e.getMessage(), e.errorCode());
      trades.appendEvent(
          t.id(),
          TradeEventType.EXIT_SENT,
          "Delta refused the closing order (%s).".formatted(e.errorCode()),
          clock.instant());
      plans.save(m.withoutPending(clock.instant()));
    } catch (RuntimeException e) {
      log.error("Trade {}: no answer to closing order {}; will look it up", t.id(), cid, e);
    }
  }

  /** Stops trying to close; only the stop-loss on the exchange protects the trade from here. */
  private void giveUpExit(ManagedTrade t, TradeManagement m) {
    Instant now = clock.instant();
    plans.save(m.exitAbandoned(now));
    String why =
        "Could not close the trade on Delta after %d tries. Check it on Delta: its stop-loss there is what protects it now."
            .formatted(m.exitAttempts());
    trades.appendEvent(t.id(), TradeEventType.EXIT_SENT, why, now);
    log.error("Trade {} {}: {}", t.id(), t.symbol(), why);
  }

  /** A working order can report a cumulative partial fill and then fill more. */
  private static boolean terminal(ExchangeOrder order) {
    return order.state() == OrderState.FILLED || order.state() == OrderState.CANCELLED;
  }

  private static boolean unclearCloseCancellation(ExchangeOrder o) {
    return o.state() == OrderState.CANCELLED
        && (o.size() <= 0
            || o.unfilledSize() < 0
            || o.unfilledSize() > o.size()
            || (o.unfilledSize() == 0
                && (o.averageFillPrice() == null || o.averageFillPrice().signum() <= 0)));
  }

  /** Looks up a manager order whose answer was lost. */
  private void resolvePending(ManagedTrade t, TradeManagement m) {
    Instant now = clock.instant();
    Optional<ExchangeOrder> order = exchange.findOrder(m.pendingClientId());
    // A cancellation with no usable quantity must pass the same book and position
    // checks as a missing close. Otherwise it can look fully filled forever.
    if (m.pendingKind() == PendingKind.EXIT) {
      order = order.filter(o -> !unclearCloseCancellation(o));
    }
    if (order.isEmpty()) {
      if (Duration.between(m.pendingSince(), now).compareTo(settings.pendingGiveUpAfter()) >= 0) {
        // A missing lookup alone cannot release the id for another close. Read the book
        // first, then the position in case the order filled between the two reads.
        if (exchange.getOpenOrders().stream()
            .anyMatch(o -> m.pendingClientId().equals(o.clientOrderId()))) {
          return;
        }
        if (m.pendingKind() == PendingKind.EXIT) {
          long held = held(t);
          if (held <= 0) {
            return; // Flat or reversed: reconciliation closes the trade or reports the difference.
          }
          if (held < m.openContracts()) {
            // Part of it is gone already. The rest must still be closed, so keep trying with that.
            log.warn("Trade {}: {} of {} contracts left to close", t.id(), held, m.openContracts());
            plans.save(m.withPartial(m.openContracts() - held, now));
            return;
          }
        } else {
          // A finished partial can disappear from the book and client lookup. Recover only
          // this trade's reduce-only order, never infer a fill from a manual position change.
          var historical = partialHistory(t, m);
          if (historical.isPresent()) {
            resolveKnownOrder(t, m, historical.get(), now);
            return;
          }
        }
        log.warn("Trade {}: pending order {} not found on Delta", t.id(), m.pendingClientId());
        plans.save(m.withoutPending(now));
      }
      return;
    }
    ExchangeOrder found = order.get();
    if (m.pendingKind() != PendingKind.EXIT
        && terminal(found)
        && !confirmedPartial(found)
        && Duration.between(m.pendingSince(), now).compareTo(settings.pendingGiveUpAfter()) >= 0) {
      found = partialHistory(t, m).orElse(found);
    }
    resolveKnownOrder(t, m, found, now);
  }

  /**
   * Ends the wait for a partial exit that is over without Delta ever saying how much it filled. A
   * trade left pending is not managed at all, neither its stop nor its targets, so the position
   * says what is left.
   */
  private void settleByPosition(
      ManagedTrade t, TradeManagement m, ExchangeOrder order, Instant now) {
    long held = held(t);
    if (held <= 0) {
      return; // Flat or reversed: reconciliation closes the trade or reports the difference.
    }
    long taken = Math.max(0, m.openContracts() - held);
    log.warn(
        "Trade {}: {} ended without a fill size; {} of {} contracts left on Delta",
        t.id(),
        m.pendingClientId(),
        held,
        m.openContracts());
    finishPartial(
        t,
        m,
        ExchangeOrder.basic(
            order.exchangeOrderId(),
            order.clientOrderId(),
            t.symbol(),
            t.direction().exitSide(),
            order.type(),
            taken,
            0,
            null,
            order.state(),
            order.createdAt()),
        now);
  }

  /** Contracts Delta holds in the trade's direction; negative when the position is reversed. */
  private long held(ManagedTrade t) {
    return exchange.getPositions().stream()
            .filter(p -> t.symbol().equals(p.symbol()))
            .mapToLong(Position::size)
            .sum()
        * t.direction().sign();
  }

  private Optional<ExchangeOrder> partialHistory(ManagedTrade t, TradeManagement m) {
    return exchange.getOrderHistory(t.symbol(), m.pendingSince().minus(HISTORY_SLACK)).stream()
        .filter(o ->
            m.pendingClientId().equals(o.clientOrderId())
                && t.symbol().equals(o.symbol())
                && o.side() == t.direction().exitSide()
                && o.reduceOnly())
        .findFirst();
  }

  // A cancelled order with no remaining quantity and no price may omit both fields.
  private static boolean confirmedPartial(ExchangeOrder order) {
    return terminal(order)
        && order.size() > 0
        && order.unfilledSize() >= 0
        && order.unfilledSize() <= order.size()
        && (order.state() == OrderState.FILLED
            || order.unfilledSize() > 0
            || (order.averageFillPrice() != null && order.averageFillPrice().signum() > 0));
  }

  private void resolveKnownOrder(ManagedTrade t, TradeManagement m, ExchangeOrder o, Instant now) {
    if (!terminal(o)) {
      return;
    }
    if (m.pendingKind() == PendingKind.PARTIAL || m.pendingKind() == PendingKind.PARTIAL2) {
      if (confirmedPartial(o)) {
        finishPartial(t, m, o, now);
      } else if (Duration.between(m.pendingSince(), now).compareTo(settings.pendingGiveUpAfter())
          >= 0) {
        // A terminal reply may be available only in order history.
        settleByPosition(t, m, o, now);
      }
    } else if (o.state() == OrderState.CANCELLED) {
      cancelledClose(t, m, o);
    }
    // A filled closing order: reconciliation records the close on its next pass.
  }

  /** Records what a partial exit took off, then moves the stop as its target asks. */
  private void finishPartial(ManagedTrade t, TradeManagement m, ExchangeOrder o, Instant now) {
    boolean second = m.pendingKind() == PendingKind.PARTIAL2;
    TradeManagement after = o.filledSize() > 0 ? applyPartial(t, m, o) : m.withoutPending(now);
    plans.save(after);
    realMarket
        .priceFor(t)
        .ifPresent(p -> {
          if (second) {
            lockProfit(t, after, p);
          } else {
            moveToBreakEven(t, after, p);
          }
        });
  }

  /** A terminal cancellation can still have reduced the position. Retry only what remains. */
  private void cancelledClose(ManagedTrade t, TradeManagement m, ExchangeOrder order) {
    if (unclearCloseCancellation(order)) {
      return; // Keep the pending id for lookup.
    }
    long filled = order.filledSize();
    if (filled >= m.openContracts()) {
      return; // Let reconciliation confirm the flat position.
    }
    Instant now = clock.instant();
    plans.save(filled == 0 ? m.withoutPending(now) : m.withPartial(filled, now));
    log.warn(
        "Trade {}: closing order {} cancelled after {} fills", t.id(), m.pendingClientId(), filled);
  }

  /** The manager's state of a trade, created from its signal the first time it is seen open. */
  TradeManagement planFor(ManagedTrade t) {
    Optional<TradeManagement> stored = plans.find(t.id());
    if (stored.isPresent()) {
      return stored.get();
    }
    Instant now = clock.instant();
    BigDecimal entry = t.entryPrice() != null ? t.entryPrice() : t.plannedEntry();
    BigDecimal risk = entry.subtract(t.stopPrice()).abs();
    PlanSeed seed =
        plans
            .seed(t.decisionId())
            .orElseGet(() -> {
              log.warn("Trade {}: no signal found; target 1 set at 1R from the entry", t.id());
              return new PlanSeed(
                  Timeframe.H1,
                  entry.add(risk.multiply(BigDecimal.valueOf(t.direction().sign()))),
                  null);
            });
    BigDecimal atr = seed.atr() != null && seed.atr().signum() > 0 ? seed.atr() : risk;
    Instant opened = t.openedAt() != null ? t.openedAt() : now;
    ExitPlan plan = ExitPlan.STANDARD;
    BigDecimal target1 = seed.target1For(t.plannedEntry());
    BigDecimal target2 = beyond(t.direction(), seed.target2For(t.plannedEntry()), target1);
    int timeStopBars = settings.timeStopBars();
    if (seed.fixedRulePlan() != null) {
      plan = seed.fixedRulePlan();
      target2 = null; // One target; the trade exits the way the rule was tested (ADR-0130).
    } else if (seed.fromStrategy()) {
      if (settings.timeStopsOn()) {
        timeStopBars = seed.timeStopBars();
      }
      BigDecimal breakEvenAtR = seed.breakEvenAtR() == null ? BigDecimal.ZERO : seed.breakEvenAtR();
      if (breakEvenAtR.signum() > 0) {
        plan = ExitPlan.FIXED_BREAK_EVEN;
        target1 =
            entry.add(
                risk.multiply(breakEvenAtR).multiply(BigDecimal.valueOf(t.direction().sign())));
      } else {
        plan = ExitPlan.FIXED;
      }
      target2 = null; // An adopted strategy exits the way it was tested.
    }
    TradeManagement m =
        new TradeManagement(
            t.id(),
            seed.timeframe(),
            target1,
            target2,
            atr,
            plan,
            ManagementStage.INITIAL,
            t.stopPrice(),
            t.filledContracts(),
            entry,
            0,
            null,
            null,
            timeStopAt(plan, opened, seed.timeframe().duration().multipliedBy(timeStopBars)),
            null,
            null,
            null,
            null,
            0,
            now);
    plans.save(m);
    log.info(
        "Trade {} {}: managing {} contracts ({} exits), target 1 {}, target 2 {}, stop {},"
            + " time stop at {}",
        t.id(),
        t.symbol(),
        m.openContracts(),
        plan,
        m.target1(),
        m.target2(),
        m.stopNow(),
        m.timeStopAt());
    return m;
  }

  /** When a trade's time is up, or {@code null} when only its stop and targets end it. */
  private Instant timeStopAt(ExitPlan plan, Instant opened, Duration usual) {
    return switch (plan) {
      case RANGE_TRIAL, NEWS_FIRST_MOVE, GOLD_NIGHT_RETURN -> opened.plus(plan.ownLimit());
      case MULTI_DAY -> null;
      default -> settings.timeStopsOn() ? opened.plus(usual) : null;
    };
  }

  /**
   * Whether a trade's time limit has passed. Off by default (ADR-0116): a trade is never closed
   * only because time went by; its stop and targets decide. Only the sideways trial (ADR-0146),
   * news trades (ADR-0168) and gold's night return (ADR-0209) always keep their limit. A trade
   * opened while time stops were on keeps its stored time but is not closed by it while they are
   * off.
   */
  private boolean timeStopReached(TradeManagement m, Instant now) {
    return (settings.timeStopsOn() || m.plan().ownLimit() != null)
        && m.timeStopAt() != null
        && !now.isBefore(m.timeStopAt());
  }

  /** A reduce-only market order that takes contracts off the trade's position. */
  private static OrderRequest closingOrder(ManagedTrade t, long contracts, String cid) {
    return new OrderRequest(
        t.symbol(),
        t.direction().exitSide(),
        OrderType.MARKET,
        contracts,
        null,
        cid,
        null,
        null,
        true);
  }

  /**
   * Target 2 when it lies past target 1 in the trade's direction; otherwise {@code null}, so a
   * signal with no real second target keeps the old plan.
   */
  private static BigDecimal beyond(Direction dir, BigDecimal target2, BigDecimal target1) {
    if (target2 == null
        || target2.subtract(target1).multiply(BigDecimal.valueOf(dir.sign())).signum() <= 0) {
      return null;
    }
    return target2;
  }

  /** The smallest distance a moved stop must keep from the price. */
  private BigDecimal minGap(TradeManagement m) {
    return m.atr().multiply(settings.minStopGapAtr());
  }

  /** The instrument's price increment (cached by the exchange adapter). */
  private BigDecimal tick(String symbol) {
    return exchange.getInstrument(symbol).tickSize();
  }

  /** Map key of an instrument and candle size. */
  private static String key(String symbol, String timeframe) {
    return symbol + "|" + timeframe;
  }

  /**
   * A signal noted for the early exit.
   *
   * @param direction its direction
   * @param at when it was decided
   * @param scalp {@code true} when it is a scalp, too small to end a swing (ADR-0121)
   */
  private record NewSignal(Direction direction, Instant at, boolean scalp) {}
}
