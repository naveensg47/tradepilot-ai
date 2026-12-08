package ai.tradepilot.marketdata.health;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Latency watchdog (ADR-0020): pauses new entries when live prices fall more than a second behind
 * the exchange, and lets them resume by itself after 30 s of health. This is system health, not a
 * user loosening, so it does not wait for the daily reset.
 *
 * <p><b>Feed lag</b> = receive time − the exchange's timestamp on the price. It trips ({@link
 * FeedHealthState#PAUSED}) when any of these holds:
 *
 * <ul>
 *   <li>the 95th percentile of lag over the last 10 s is above 1,000 ms;
 *   <li>no price at all has arrived for 5 s (feed silent or down);
 *   <li>a lag below −500 ms: the host clock runs ahead of the exchange, so no timing is trustworthy
 *       (fix: NTP time sync, see docs/setup);
 *   <li>3 order acknowledgements in an hour took longer than 3 s (fed by the execution module from
 *       Phase 2c).
 * </ul>
 *
 * <p>The per-instrument "no tick for 5 s" rule is checked by the discipline layer for the
 * instrument it is about to trade, through {@link #lastTickAge(String)}.
 *
 * <p>Price events arrive many times a second, so {@link #onTicker} only appends to a small window;
 * the evaluation runs once a second on the scheduler thread.
 */
@Component
public class LatencyWatchdog {

  private static final Logger log = LoggerFactory.getLogger(LatencyWatchdog.class);
  private static final Duration HOUR = Duration.ofHours(1);

  private final FeedHealthSettings settings;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final Timer lagTimer;

  private final Map<String, Instant> lastTickAt = new ConcurrentHashMap<>();
  private final Deque<Sample> samples = new ArrayDeque<>();
  private final Deque<Instant> slowAcks = new ArrayDeque<>();
  private final Instant startedAt;

  private volatile FeedHealth current;
  private Instant healthySince;

  /**
   * @param settings thresholds
   * @param events publisher for state changes
   * @param meters metrics registry; feed lag is exported as timer {@code tradepilot.feed.lag}
   * @param clock time source
   */
  public LatencyWatchdog(
      FeedHealthSettings settings,
      ApplicationEventPublisher events,
      MeterRegistry meters,
      Clock clock) {
    this.settings = settings;
    this.events = events;
    this.clock = clock;
    this.lagTimer =
        Timer.builder("tradepilot.feed.lag")
            .description("Delay from the exchange's price timestamp to its arrival here")
            .publishPercentiles(0.5, 0.95, 0.99)
            .register(meters);
    this.startedAt = clock.instant();
    this.current =
        new FeedHealth(
            FeedHealthState.PAUSED,
            "Waiting for the first prices",
            startedAt,
            null,
            Map.of(),
            null);
  }

  /**
   * Records the lag of one price update. Called for every tick, so it only appends.
   *
   * @param event the price update
   */
  @EventListener
  public void onTicker(TickerUpdatedEvent event) {
    Ticker ticker = event.ticker();
    Instant now = clock.instant();
    lastTickAt.put(ticker.symbol(), now);
    if (ticker.timestamp() == null) {
      return;
    }
    long lagMs = Duration.between(ticker.timestamp(), now).toMillis();
    if (lagMs >= 0) {
      lagTimer.record(lagMs, TimeUnit.MILLISECONDS);
    }
    synchronized (samples) {
      samples.addLast(new Sample(now, lagMs));
    }
  }

  /**
   * Records how long the exchange took to acknowledge an order (Phase 2c execution calls this).
   *
   * @param took time from sending the order to the exchange's answer
   */
  public void recordOrderAck(Duration took) {
    if (took.compareTo(settings.slowAck()) > 0) {
      log.warn("Slow order acknowledgement: {} ms", took.toMillis());
      synchronized (slowAcks) {
        slowAcks.addLast(clock.instant());
      }
    }
  }

  /**
   * Milliseconds since the last price of one instrument arrived.
   *
   * @param symbol instrument symbol
   * @return the age, or {@code null} if no price arrived since startup
   */
  public Duration lastTickAge(String symbol) {
    Instant at = lastTickAt.get(symbol);
    return at == null ? null : Duration.between(at, clock.instant());
  }

  /** Returns the latest snapshot (evaluated once a second). */
  public FeedHealth health() {
    return current;
  }

  /** Re-evaluates the thresholds once a second and publishes a change of state. */
  @Scheduled(fixedDelay = 1000, initialDelay = 1000)
  public synchronized void evaluate() {
    Instant now = clock.instant();
    long[] lags = recentLags(now);
    Long p95 = lags.length == 0 ? null : percentile95(lags);
    String trip = tripReason(now, lags, p95);
    Map<String, Long> ages = new HashMap<>();
    lastTickAt.forEach((symbol, at) -> ages.put(symbol, Duration.between(at, now).toMillis()));

    FeedHealth previous = current;
    FeedHealth next;
    if (trip != null) {
      healthySince = null;
      next =
          new FeedHealth(
              FeedHealthState.PAUSED,
              trip,
              previous.healthy() ? now : previous.since(),
              p95,
              ages,
              null);
    } else if (previous.healthy()) {
      next = new FeedHealth(FeedHealthState.HEALTHY, null, previous.since(), p95, ages, null);
    } else {
      if (healthySince == null) {
        healthySince = now;
      }
      Instant resumesAt = healthySince.plus(settings.recoverAfter());
      next =
          now.isBefore(resumesAt)
              ? new FeedHealth(
                  FeedHealthState.PAUSED,
                  "Prices look healthy again; waiting to be sure",
                  previous.since(),
                  p95,
                  ages,
                  resumesAt)
              : new FeedHealth(FeedHealthState.HEALTHY, null, now, p95, ages, null);
    }
    current = next;
    if (next.state() != previous.state()) {
      if (next.healthy()) {
        log.info("Latency watchdog: prices healthy again, entries may resume (p95 {} ms)", p95);
      } else {
        log.warn("Latency watchdog PAUSED entries: {}", trip);
      }
      events.publishEvent(new FeedHealthChangedEvent(next));
    } else if (trip != null && !trip.equals(previous.reason())) {
      log.info("Latency watchdog still paused: {}", trip);
    }
  }

  /** Returns the trip reason in plain words, or {@code null} when every check passes. */
  private String tripReason(Instant now, long[] lags, Long p95) {
    Instant last = lastTickAt.values().stream().max(Instant::compareTo).orElse(null);
    Instant silentSince = last == null ? startedAt : last;
    if (Duration.between(silentSince, now).compareTo(settings.maxSilence()) > 0) {
      return last == null
          ? "No live prices received yet"
          : "No live prices for %d s".formatted(Duration.between(last, now).toSeconds());
    }
    long minLag = Arrays.stream(lags).min().orElse(0);
    if (minLag < -settings.maxClockAhead().toMillis()) {
      return "This computer's clock is %d ms ahead of the exchange; turn on time sync"
          .formatted(-minLag);
    }
    if (p95 != null && p95 > settings.maxLagP95().toMillis()) {
      return "Prices arrive %d ms late (limit %d ms)"
          .formatted(p95, settings.maxLagP95().toMillis());
    }
    int slow = recentSlowAcks(now);
    if (slow >= settings.maxSlowAcksPerHour()) {
      return "%d slow order confirmations in the last hour".formatted(slow);
    }
    return null;
  }

  /** Drops samples older than the window and returns the remaining lags. */
  private long[] recentLags(Instant now) {
    Instant cutoff = now.minus(settings.window());
    List<Long> lags = new ArrayList<>();
    synchronized (samples) {
      while (!samples.isEmpty() && samples.peekFirst().at().isBefore(cutoff)) {
        samples.removeFirst();
      }
      samples.forEach(s -> lags.add(s.lagMs()));
    }
    return lags.stream().mapToLong(Long::longValue).toArray();
  }

  /** Drops acknowledgements older than an hour and counts the rest. */
  private int recentSlowAcks(Instant now) {
    Instant cutoff = now.minus(HOUR);
    synchronized (slowAcks) {
      while (!slowAcks.isEmpty() && slowAcks.peekFirst().isBefore(cutoff)) {
        slowAcks.removeFirst();
      }
      return slowAcks.size();
    }
  }

  /** Nearest-rank 95th percentile. */
  static long percentile95(long[] values) {
    long[] sorted = values.clone();
    Arrays.sort(sorted);
    int rank = (int) Math.ceil(0.95 * sorted.length);
    return sorted[Math.max(0, rank - 1)];
  }

  /** One lag measurement. */
  private record Sample(Instant at, long lagMs) {}
}
