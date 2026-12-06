package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Detects candle closes and keeps the candle table gap-free.
 *
 * <p>On every poll it compares the newest stored candle with the newest candle that should have
 * closed by now. If it is behind, it backfills the gap (or the configured history on first start)
 * and publishes a {@link CandleClosedEvent} for the freshly closed candle only, never for
 * historical backfill. ShedLock makes sure only one instance polls when several are running.
 */
@Component
@ConditionalOnMarketDataEnabled
public class CandleCloseWatcher {

  private static final Logger log = LoggerFactory.getLogger(CandleCloseWatcher.class);
  private static final String CORRELATION_ID = "correlationId";

  private final CandleIngestor ingestor;
  private final CandleRepository repository;
  private final ApplicationEventPublisher events;
  private final MarketDataProperties properties;
  private final Clock clock;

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

  /** Scheduled entry point; exchange failures are logged and retried on the next poll. */
  @Scheduled(
      fixedDelayString = "${tradepilot.marketdata.poll-interval:15s}",
      initialDelayString = "${tradepilot.marketdata.initial-delay:5s}")
  @SchedulerLock(name = "candle-close-watcher", lockAtMostFor = "PT5M")
  public void poll() {
    MDC.put(CORRELATION_ID, UUID.randomUUID().toString());
    try {
      checkForClosedCandle();
    } catch (ExchangeException e) {
      log.error(
          "Candle poll failed ({}), will retry next interval: {}", e.errorCode(), e.getMessage());
    } catch (RuntimeException e) {
      log.error("Unexpected error in candle poll, will retry next interval", e);
    } finally {
      MDC.remove(CORRELATION_ID);
    }
  }

  /**
   * Performs one check. Package-private so tests can call it without the scheduler.
   *
   * @return the candle announced in this check, if any
   */
  Optional<Candle> checkForClosedCandle() {
    String symbol = properties.symbol();
    Timeframe timeframe = properties.resolvedTimeframe();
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
            .orElseGet(
                () -> timeframe.floor(now.minus(properties.backfillDays(), ChronoUnit.DAYS)));
    if (latest.isEmpty()) {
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

    if (fresh.isPresent()) {
      Candle candle = fresh.get();
      log.info(
          "Candle closed: {} {} open={} close={} volume={}",
          symbol,
          timeframe.code(),
          candle.openTime(),
          candle.close(),
          candle.volume());
      events.publishEvent(new CandleClosedEvent(candle, now));
    } else {
      warnIfStale(symbol, timeframe, latest.orElse(null), expected, now);
    }
    return fresh;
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
      log.debug("Candle {} not available yet from exchange; will retry", expected);
    }
  }
}
