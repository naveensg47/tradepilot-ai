package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Detects candle closes and keeps the candle table gap-free, for every configured instrument and
 * candle size (15 min, 1 hour and 4 hours by default, ADR-0025).
 *
 * <p>On every poll, and for each symbol, it compares the newest stored candle with the newest
 * candle that should have closed by now. If it is behind, it backfills the gap (or the configured
 * history on first start) and publishes a {@link CandleClosedEvent} for the freshly closed candle
 * only, never for historical backfill; a close seen too late is marked late (R08, ADR-0081). Once
 * per symbol after startup it also tops up older history when less than {@code backfillDays} is
 * stored, because the regime classifier compares today's volatility with about 90 days of candles.
 * ShedLock makes sure only one instance polls.
 */
@Component
@ConditionalOnMarketDataEnabled
public class CandleCloseWatcher {

  private static final Logger log = LoggerFactory.getLogger(CandleCloseWatcher.class);
  private static final String CORRELATION_ID = "correlationId";

  /**
   * Extra candles stored before the backfill window: indicators need about 300 candles of warm-up
   * (EMA 200), so the analysis and target check cover the whole window even for 4 hour candles.
   */
  static final int WARM_UP_BARS = 300;

  private final CandleIngestor ingestor;
  private final CandleRepository repository;
  private final ApplicationEventPublisher events;
  private final MarketDataProperties properties;
  private final Clock clock;

  /** Symbol and timeframe pairs whose older history was already checked since startup. */
  private final Set<String> historyChecked = ConcurrentHashMap.newKeySet();

  /**
   * @param ingestor fetches and stores candles
   * @param repository candle store
   * @param events Spring event publisher
   * @param properties market data settings
   * @param clock time source
   */
  public CandleCloseWatcher(
      CandleIngestor ingestor,
      CandleRepository repository,
      ApplicationEventPublisher events,
      MarketDataProperties properties,
      Clock clock) {
    this.ingestor = ingestor;
    this.repository = repository;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  /** Scheduled entry point; failures are logged per symbol and retried on the next poll. */
  @Scheduled(
      fixedDelayString = "${tradepilot.marketdata.poll-interval:15s}",
      initialDelayString = "${tradepilot.marketdata.initial-delay:5s}")
  @SchedulerLock(name = "candle-close-watcher", lockAtMostFor = "PT5M")
  public void poll() {
    MDC.put(CORRELATION_ID, UUID.randomUUID().toString());
    try {
      checkForClosedCandles();
    } finally {
      MDC.remove(CORRELATION_ID);
    }
  }

  /**
   * Checks every configured symbol and timeframe. A failure on one never blocks the others.
   * Package-private so tests can call it without the scheduler.
   *
   * <p>Three steps, so recipients see a stable order and complete data (R08, ADR-0081): first every
   * symbol and size is brought up to date, then the closes are announced (symbols in configured
   * order, shortest candle first), and only then is older history topped up. A 15 minute read
   * therefore always finds the 1 hour candle that closed at the same moment already stored, and a
   * slow history top-up at start-up never delays an announcement.
   *
   * @return the candles announced in this check, at most one per symbol and timeframe
   */
  List<Candle> checkForClosedCandles() {
    List<Candle> fresh = new ArrayList<>();
    for (String symbol : properties.symbols()) {
      for (Timeframe timeframe : properties.resolvedTimeframes()) {
        guarded(symbol, timeframe, () -> ingestClosed(symbol, timeframe).ifPresent(fresh::add));
      }
    }
    List<Candle> announced = new ArrayList<>();
    for (Candle candle : fresh) {
      guarded(
          candle.symbol(),
          candle.timeframe(),
          () -> {
            announce(candle);
            announced.add(candle);
          });
    }
    for (String symbol : properties.symbols()) {
      for (Timeframe timeframe : properties.resolvedTimeframes()) {
        guarded(symbol, timeframe, () -> topUpHistoryOnce(symbol, timeframe));
      }
    }
    return announced;
  }

  /** Runs one step for one symbol and size; a failure is logged and retried on the next poll. */
  private void guarded(String symbol, Timeframe timeframe, Runnable step) {
    try {
      step.run();
    } catch (ExchangeException e) {
      log.error(
          "Candle poll for {} {} failed ({}), will retry next interval: {}",
          symbol,
          timeframe.code(),
          e.errorCode(),
          e.getMessage());
    } catch (RuntimeException e) {
      log.error(
          "Unexpected error in candle poll for {} {}, will retry next interval",
          symbol,
          timeframe.code(),
          e);
    }
  }

  /**
   * Performs one check for one symbol and timeframe and announces the close at once.
   *
   * @param symbol instrument symbol
   * @param timeframe candle size
   * @return the candle announced in this check, if any
   */
  Optional<Candle> checkForClosedCandle(String symbol, Timeframe timeframe) {
    Optional<Candle> fresh = ingestClosed(symbol, timeframe);
    fresh.ifPresent(this::announce);
    return fresh;
  }

  /**
   * Stores any missing candles of one symbol and size, without announcing anything.
   *
   * @param symbol instrument symbol
   * @param timeframe candle size
   * @return the newest closed candle, when it was stored in this check
   */
  private Optional<Candle> ingestClosed(String symbol, Timeframe timeframe) {
    Instant now = clock.instant();
    Instant expected = timeframe.lastClosedOpenTime(now);
    Optional<Instant> latest = repository.findLatestOpenTime(symbol, timeframe);

    if (latest.isPresent() && !latest.get().isBefore(expected)) {
      log.debug(
          "Up to date: latest {} {} candle opened at {}", symbol, timeframe.code(), latest.get());
      return Optional.empty();
    }

    Instant from =
        latest
            .map(open -> open.plus(timeframe.duration()))
            .orElseGet(() -> historyStart(timeframe));
    if (latest.isEmpty()) {
      historyChecked.add(symbol + "|" + timeframe.code());
      log.info(
          "No {} {} candles stored; backfilling {} day(s) from {}",
          symbol,
          timeframe.code(),
          properties.backfillDays(),
          from);
    }

    List<Candle> stored =
        ingestor.ingest(symbol, timeframe, from, expected.plus(timeframe.duration()));
    Optional<Candle> fresh =
        stored.stream().filter(candle -> candle.openTime().equals(expected)).findFirst();
    if (fresh.isEmpty()) {
      warnIfStale(symbol, timeframe, latest.orElse(null), expected, now);
    }
    return fresh;
  }

  /**
   * Announces one stored close, marked late when it is seen too long after the candle ended.
   *
   * @param candle the newly stored closed candle
   */
  private void announce(Candle candle) {
    CandleClosedEvent event =
        CandleClosedEvent.seen(candle, clock.instant(), properties.lateCloseAfter());
    if (event.late()) {
      log.warn(
          "Candle closed: {} {} open={} close={} seen {} s after it closed (limit {} s): late, no"
              + " new read or trade will start from it",
          candle.symbol(),
          candle.timeframe().code(),
          candle.openTime(),
          candle.close(),
          event.lag().toSeconds(),
          properties.lateCloseAfter().toSeconds());
    } else {
      log.info(
          "Candle closed: {} {} open={} close={} volume={}",
          candle.symbol(),
          candle.timeframe().code(),
          candle.openTime(),
          candle.close(),
          candle.volume());
    }
    events.publishEvent(event);
  }

  /**
   * Loads older candles once per symbol when the stored history starts later than {@code
   * backfillDays} ago, for example after raising the setting from 30 to 90 days. When the stored
   * candles came from another source (ADR-0034), the whole window is read again instead.
   */
  private void topUpHistoryOnce(String symbol, Timeframe timeframe) {
    if (!historyChecked.add(symbol + "|" + timeframe.code())) {
      return;
    }
    Instant wanted = historyStart(timeframe);
    String source = ingestor.sourceName();
    if (!repository.findSource(symbol, timeframe).map(source::equals).orElse(false)) {
      // Candles stored from another source (for example the testnet before ADR-0034) are replaced
      // in place: every candle of the window is read again and overwritten.
      log.info(
          "Reloading {} {} history from {} (stored candles came from another source)",
          symbol,
          timeframe.code(),
          source);
      ingestor.ingest(symbol, timeframe, wanted, clock.instant());
      repository.saveSource(symbol, timeframe, source);
      return;
    }
    Optional<Instant> earliest = repository.findEarliestOpenTime(symbol, timeframe);
    if (earliest.isPresent() && earliest.get().isAfter(wanted)) {
      log.info(
          "Topping up {} {} history: stored from {}, want from {}",
          symbol,
          timeframe.code(),
          earliest.get(),
          wanted);
      ingestor.ingest(symbol, timeframe, wanted, earliest.get());
    }
  }

  /** Returns the open time of the oldest candle of this size that should be stored. */
  private Instant historyStart(Timeframe timeframe) {
    return timeframe.floor(
        clock
            .instant()
            .minus(properties.backfillDays(), ChronoUnit.DAYS)
            .minus(timeframe.duration().multipliedBy(WARM_UP_BARS)));
  }

  /** Logs at WARN when the exchange has not delivered a candle for too long (TDD 10.3). */
  private void warnIfStale(
      String symbol, Timeframe timeframe, Instant latest, Instant expected, Instant now) {
    Duration lag = Duration.between(expected.plus(timeframe.duration()), now);
    Duration staleAfter = timeframe.duration().multipliedBy(properties.staleAfterIntervals());
    if (lag.compareTo(staleAfter) >= 0) {
      log.warn(
          "No {} {} candle for {} (latest stored {}); market data may be stale",
          symbol,
          timeframe.code(),
          lag,
          latest);
    } else {
      log.debug("Candle {} {} not available yet from exchange; will retry", symbol, expected);
    }
  }
}
