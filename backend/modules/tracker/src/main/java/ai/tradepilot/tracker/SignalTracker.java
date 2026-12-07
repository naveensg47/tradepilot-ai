package ai.tradepilot.tracker;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.live.ConditionalOnLivePricesEnabled;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * Follows every open signal as a paper trade (ADR-0019).
 *
 * <ul>
 *   <li><b>At startup</b> it loads the open signals and replays the stored candles since each was
 *       last checked, so a stop or target hit while the application was down is not missed.
 *   <li><b>On {@link SignalCreatedEvent}</b> it starts following the new signal.
 *   <li><b>On every {@link TickerUpdatedEvent}</b> (about one a second per instrument) it applies
 *       the price in memory and writes to the database only when a signal changes state.
 * </ul>
 *
 * <p>All methods are {@code synchronized}: ticks arrive on the exchange thread and new signals on
 * the decision pipeline's thread, and the work per tick is tiny, so one lock is the simplest
 * correct choice. A failed write keeps the old in-memory state, so the step is retried on the next
 * price.
 */
@Service
@ConditionalOnLivePricesEnabled
public class SignalTracker {

  private static final Logger log = LoggerFactory.getLogger(SignalTracker.class);

  private final SignalTrackingRepository repository;
  private final CandleRepository candles;
  private final TrackerSettings settings;
  private final Clock clock;

  /** Open signals by symbol. Guarded by {@code this}. */
  private final Map<String, List<TrackedSignal>> open = new HashMap<>();

  /**
   * @param repository tracking storage
   * @param candles stored candles, for replay after downtime
   * @param settings entry window and time stop
   * @param clock time source
   */
  @Autowired
  public SignalTracker(
      SignalTrackingRepository repository,
      CandleRepository candles,
      TrackerSettings settings,
      Clock clock) {
    this.repository = repository;
    this.candles = candles;
    this.settings = settings;
    this.clock = clock;
  }

  /** Loads open signals and catches up on what happened while the application was down. */
  @EventListener(ApplicationReadyEvent.class)
  public synchronized void start() {
    List<TrackedSignal> stored = repository.findOpen();
    Instant now = clock.instant();
    int closed = 0;
    for (TrackedSignal signal : stored) {
      TrackedSignal current = catchUp(signal, now);
      if (current.tracking().status().isOpen()) {
        add(current);
      } else {
        closed++;
      }
    }
    log.info(
        "Signal tracker started: {} open signal(s), {} closed while the app was down",
        stored.size() - closed,
        closed);
  }

  /**
   * Starts following a freshly created signal.
   *
   * @param event the stored decision with its signal
   */
  @EventListener
  public synchronized void onSignalCreated(SignalCreatedEvent event) {
    TrackedSignal signal = TrackedSignal.of(event.decision());
    add(signal);
    log.info(
        "Tracking signal {} {} {}: entry {} stop {} until {}",
        signal.decisionId(),
        signal.symbol(),
        signal.direction(),
        signal.levels().entry(),
        signal.levels().stop(),
        signal.entryDeadline(settings));
  }

  /**
   * Applies a live price to the open signals of its instrument.
   *
   * @param event the new price
   */
  @EventListener
  public synchronized void onTicker(TickerUpdatedEvent event) {
    Ticker ticker = event.ticker();
    List<TrackedSignal> signals = open.get(ticker.symbol());
    if (signals == null || signals.isEmpty() || ticker.lastPrice() == null) {
      return;
    }
    Instant at = ticker.timestamp() != null ? ticker.timestamp() : clock.instant();
    List<TrackedSignal> next = new ArrayList<>(signals.size());
    for (TrackedSignal signal : signals) {
      var progress =
          PaperTradeRules.onPrice(signal, ticker.lastPrice(), at, PriceSource.LIVE, settings);
      TrackedSignal kept = store(signal, progress);
      if (kept.tracking().status().isOpen()) {
        next.add(kept);
      }
    }
    open.put(ticker.symbol(), next);
  }

  /**
   * @return how many signals are being followed, for tests and diagnostics
   */
  public synchronized int openCount() {
    return open.values().stream().mapToInt(List::size).sum();
  }

  /** Replays stored candles from the last check to now. */
  private TrackedSignal catchUp(TrackedSignal signal, Instant now) {
    Instant from = signal.timeframe().floor(signal.checkedUntil());
    List<Candle> missed = candles.findRange(signal.symbol(), signal.timeframe(), from, now);
    TrackedSignal current = signal;
    for (Candle candle : missed) {
      current = store(current, PaperTradeRules.onCandle(current, candle, settings));
      if (!current.tracking().status().isOpen()) {
        break;
      }
    }
    if (!missed.isEmpty()) {
      log.info(
          "Replayed {} candle(s) for signal {} {}: now {}",
          missed.size(),
          signal.decisionId(),
          signal.symbol(),
          current.tracking().status());
    }
    return current;
  }

  /**
   * Stores a state change. Returns the new state when stored (or when nothing changed), and the old
   * state when the write failed, so the step happens again on the next price.
   */
  private TrackedSignal store(TrackedSignal before, PaperTradeRules.Progress progress) {
    if (!progress.changed()) {
      return progress.signal();
    }
    try {
      repository.save(progress);
    } catch (DataAccessException e) {
      log.error(
          "Could not store tracker step for signal {}; will retry on the next price",
          before.decisionId(),
          e);
      return before;
    }
    TrackedSignal after = progress.signal();
    for (SignalEvent e : progress.events()) {
      log.info(
          "Signal {} {} {}: {} at {} ({})",
          after.decisionId(),
          after.symbol(),
          after.direction(),
          e.type(),
          e.price(),
          e.source());
    }
    if (!after.tracking().status().isOpen()) {
      log.info(
          "Signal {} closed {} with {} R (best target {})",
          after.decisionId(),
          after.tracking().status(),
          after.tracking().resultR(),
          after.tracking().bestTarget());
    }
    return after;
  }

  /** Adds a signal to the open book. */
  private void add(TrackedSignal signal) {
    open.computeIfAbsent(signal.symbol(), s -> new ArrayList<>()).add(signal);
  }
}
