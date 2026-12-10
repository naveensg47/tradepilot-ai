package ai.tradepilot.backtest.research.history;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.HistoricalCandleSource;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Loads research history from the {@link HistoricalCandleSource} into {@code research_candle}
 * (ADR-0030): older candles down to the asked start (once; an instrument's history begins at its
 * listing), and newer candles up to the last closed one. Work is stored in chunks of about 30 days,
 * so a stopped backfill resumes where it was.
 */
@Service
public class HistoryBackfill {

  private static final Logger log = LoggerFactory.getLogger(HistoryBackfill.class);

  /** Candles fetched and stored per step. */
  static final int CHUNK_CANDLES = 8000;

  private final HistoricalCandleSource source;
  private final ResearchCandleRepository repository;
  private final Clock clock;

  /**
   * @param source the public candle history
   * @param repository research candle storage
   * @param clock time source
   */
  public HistoryBackfill(
      HistoricalCandleSource source, ResearchCandleRepository repository, Clock clock) {
    this.source = source;
    this.repository = repository;
    this.clock = clock;
  }

  /**
   * Makes sure history from {@code days} ago (plus {@code warmUpCandles}) up to the last closed
   * candle is stored, as far as the source has it.
   *
   * @param symbol instrument
   * @param timeframe candle size
   * @param days days of history wanted
   * @param warmUpCandles extra candles before that, for indicators
   * @param progress receives short progress lines for the user
   * @return what is stored afterwards
   */
  public HistoryCoverage ensure(
      String symbol, Timeframe timeframe, int days, int warmUpCandles, Consumer<String> progress) {
    Instant now = clock.instant();
    Instant end = timeframe.floor(now); // open time of the forming candle: excluded
    Instant wanted =
        timeframe.floor(
            now.minus(days, ChronoUnit.DAYS)
                .minus(timeframe.duration().multipliedBy(warmUpCandles)));
    HistoryCoverage before = repository.coverage(symbol, timeframe);
    Instant askedFrom = repository.requestedFrom(symbol, timeframe).orElse(null);

    int written = 0;
    if (before.candles() == 0) {
      written += load(symbol, timeframe, wanted, end, progress);
    } else {
      Instant olderEnd =
          askedFrom != null && askedFrom.isBefore(before.from()) ? askedFrom : before.from();
      if (wanted.isBefore(olderEnd)) {
        written += load(symbol, timeframe, wanted, olderEnd, progress);
      }
      Instant newerFrom = before.to().plus(timeframe.duration());
      if (newerFrom.isBefore(end)) {
        written += load(symbol, timeframe, newerFrom, end, progress);
      }
    }
    if (askedFrom == null || wanted.isBefore(askedFrom)) {
      repository.markRequested(symbol, timeframe, wanted, now);
    }
    HistoryCoverage after = repository.coverage(symbol, timeframe);
    log.info(
        "Research history {} {}: {} candle(s) from {} to {} ({} new)",
        symbol,
        timeframe.code(),
        after.candles(),
        after.from(),
        after.to(),
        written);
    return after;
  }

  /** Fetches and stores {@code [from, to)} in chunks, newest chunk last. */
  private int load(
      String symbol, Timeframe timeframe, Instant from, Instant to, Consumer<String> progress) {
    Duration chunk = timeframe.duration().multipliedBy(CHUNK_CANDLES);
    int written = 0;
    for (Instant start = from; start.isBefore(to); start = start.plus(chunk)) {
      Instant stop = start.plus(chunk).isBefore(to) ? start.plus(chunk) : to;
      List<Candle> candles = source.getCandles(symbol, timeframe, start, stop);
      written += repository.upsertAll(candles, source.name());
      progress.accept(
          "Loading %s %s candles: %s"
              .formatted(symbol, timeframe.code(), stop.toString().substring(0, 10)));
      log.debug(
          "Research backfill {} {} [{}, {}): {} candle(s)",
          symbol,
          timeframe.code(),
          start,
          stop,
          candles.size());
    }
    return written;
  }
}
