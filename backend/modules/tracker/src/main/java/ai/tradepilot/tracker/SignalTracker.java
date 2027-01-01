package ai.tradepilot.tracker;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.marketdata.CandleFeed;
import ai.tradepilot.marketdata.live.ConditionalOnLivePricesEnabled;
import ai.tradepilot.marketdata.live.RealMarketPriceEvent;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Follows every open signal as a paper trade (ADR-0019).
 *
 * <ul>
 *   <li><b>After a gap</b> (the application was stopped, the computer slept or the feed was cut) it
 *       first replays the market's 1-minute candles of the gap (ADR-0170). Live prices are not
 *       applied to a signal until that is done, so a stop passed in the gap is never skipped.
 *   <li><b>On {@link SignalCreatedEvent}</b> it starts following the new signal.
 *   <li><b>On every {@link RealMarketPriceEvent}</b> (several a second per instrument) it applies
 *       the price in memory and writes to the database only when a signal changes state. Ideas are
 *       planned on the real market, so they are scored there too: the testnet's own price, which
 *       can stay several points away, is never used (ADR-0170).
 * </ul>
 *
 * <p>All methods are {@code synchronized}: ticks arrive on the exchange thread and new signals on
 * the decision pipeline's thread, and the work per tick is tiny, so one lock is the simplest
 * correct choice. Only the candle download runs outside the lock, so prices never wait for it. A
 * failed write keeps the old in-memory state, so the step is retried on the next price.
 */
@Service
@ConditionalOnLivePricesEnabled
public class SignalTracker {

  private static final Logger log = LoggerFactory.getLogger(SignalTracker.class);

  /** Longest silence between two prices of a signal that does not count as a gap. */
  static final Duration MAX_SILENCE = Duration.ofSeconds(60);

  /** A replay is complete when the newest candle is at most this old: quiet minutes have none. */
  static final Duration NEWEST_CANDLE_AGE = Duration.ofMinutes(5);

  /** Candles are read this much at a time. */
  private static final Duration CHUNK = Duration.ofDays(1);

  private final SignalTrackingRepository repository;
  private final CandleFeed candles;
  private final TrackerSettings settings;
  private final Clock clock;

  /** Open signals by symbol. Guarded by {@code this}. */
  private final Map<String, List<TrackedSignal>> open = new HashMap<>();

  /** Decision ids of open signals that must replay a gap first. Guarded by {@code this}. */
  private final Set<Long> behind = new HashSet<>();

  /**
   * @param repository tracking storage
   * @param candles the market's candles, for replay after a gap
   * @param settings entry window and time stop
   * @param clock time source
   */
  @Autowired
  public SignalTracker(
      SignalTrackingRepository repository,
      CandleFeed candles,
      TrackerSettings settings,
      Clock clock) {
    this.repository = repository;
    this.candles = candles;
    this.settings = settings;
    this.clock = clock;
  }

  /** Loads the open signals. Each first replays what happened while the application was down. */
  @EventListener(ApplicationReadyEvent.class)
  public synchronized void start() {
    List<TrackedSignal> stored = repository.findOpen();
    for (TrackedSignal signal : stored) {
      behind.add(signal.decisionId());
      add(signal);
    }
    log.info("Signal tracker started: {} open signal(s), replaying the time since", stored.size());
  }

  /** Replays the gap of every signal that has one; what fails is tried again on the next pass. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "PT5S",
      fixedDelayString = "PT10S")
  public void catchUp() {
    for (TrackedSignal signal : signalsBehind()) {
      try {
        catchUp(signal);
      } catch (RuntimeException e) {
        log.warn(
            "Signal {} {}: candles of the gap since {} not replayed, will retry: {}",
            signal.decisionId(),
            signal.symbol(),
            signal.checkedUntil(),
            e.getMessage());
      }
    }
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
  public synchronized void onPrice(RealMarketPriceEvent event) {
    if (!event.realMarket()) {
      // The testnet standing in for a silent real-market feed: candles fill the gap afterwards.
      return;
    }
    List<TrackedSignal> signals = open.get(event.symbol());
    if (signals == null || signals.isEmpty()) {
      return;
    }
    Instant at = event.at();
    List<TrackedSignal> next = new ArrayList<>(signals.size());
    for (TrackedSignal signal : signals) {
      if (hasGap(signal, at)) {
        next.add(signal);
        continue;
      }
      var progress = PaperTradeRules.onPrice(signal, event.price(), at, PriceSource.LIVE, settings);
      TrackedSignal kept = store(signal, progress);
      if (kept.tracking().status().isOpen()) {
        next.add(kept);
      }
    }
    open.put(event.symbol(), next);
  }

  /**
   * @return how many signals are being followed, for tests and diagnostics
   */
  public synchronized int openCount() {
    return open.values().stream().mapToInt(List::size).sum();
  }

  /** Whether prices are missing between a signal's last check and {@code at}; remembers it. */
  private boolean hasGap(TrackedSignal signal, Instant at) {
    if (behind.contains(signal.decisionId())) {
      return true;
    }
    if (Duration.between(signal.checkedUntil(), at).compareTo(MAX_SILENCE) <= 0) {
      return false;
    }
    log.debug(
        "Signal {} {}: no price since {}; replaying candles first",
        signal.decisionId(),
        signal.symbol(),
        signal.checkedUntil());
    behind.add(signal.decisionId());
    return true;
  }

  /** The signals with a gap to replay, also when no price arrives at all. */
  private synchronized List<TrackedSignal> signalsBehind() {
    Instant now = clock.instant();
    return open.values().stream().flatMap(List::stream).filter(s -> hasGap(s, now)).toList();
  }

  /** Reads and replays 1-minute candles from the last check to now, a day at a time. */
  private void catchUp(TrackedSignal signal) {
    Instant from = Timeframe.M1.floor(signal.checkedUntil());
    TrackedSignal current = signal;
    Instant newest = null;
    int count = 0;
    while (true) {
      Instant now = clock.instant();
      Instant to = from.plus(CHUNK).isBefore(now) ? from.plus(CHUNK) : now;
      List<Candle> chunk = candles.candles(signal.symbol(), Timeframe.M1, from, to);
      boolean last = !to.isBefore(now);
      if (!chunk.isEmpty()) {
        newest = chunk.getLast().openTime();
        count += chunk.size();
      }
      // Without a recent candle the exchange may only be late: wait instead of skipping the gap.
      boolean complete = last && newest != null && !newest.isBefore(now.minus(NEWEST_CANDLE_AGE));
      Replay replay = apply(current, chunk, now, complete);
      current = replay.signal();
      if (!replay.stored() || !current.tracking().status().isOpen() || last) {
        break;
      }
      from = to;
    }
    log.info(
        "Replayed {} candle(s) for signal {} {}: now {}",
        count,
        signal.decisionId(),
        signal.symbol(),
        current.tracking().status());
  }

  /**
   * Applies candles to a signal and puts the result in the open book.
   *
   * @param complete whether they reach up to {@code now}, so live prices may follow
   */
  private synchronized Replay apply(
      TrackedSignal signal, List<Candle> chunk, Instant now, boolean complete) {
    TrackedSignal current = signal;
    boolean stored = true;
    for (Candle candle : chunk) {
      var progress = PaperTradeRules.onCandle(current, candle, now, settings);
      TrackedSignal after = store(current, progress);
      stored = after == progress.signal();
      current = after;
      if (!stored || !current.tracking().status().isOpen()) {
        break;
      }
    }
    boolean isOpen = current.tracking().status().isOpen();
    if (isOpen && stored && complete) {
      current = current.with(current.tracking(), now);
    }
    if (!isOpen || (stored && complete)) {
      behind.remove(signal.decisionId());
    }
    List<TrackedSignal> signals = open.get(signal.symbol());
    signals.removeIf(s -> s.decisionId() == signal.decisionId());
    if (isOpen) {
      signals.add(current);
    }
    return new Replay(current, stored);
  }

  /** The signal after a replay, and whether every step was stored. */
  private record Replay(TrackedSignal signal, boolean stored) {}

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
