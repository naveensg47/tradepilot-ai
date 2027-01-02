package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.history.HistoryBackfill;
import ai.tradepilot.backtest.research.history.ResearchCandleRepository;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.InstrumentCatalog;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Loads one market's past for a test (ADR-0137): missing candles, costs and funding included. */
@Component
public class PastMarketLoader {

  private static final Logger log = LoggerFactory.getLogger(PastMarketLoader.class);

  /** Days before the first moment that indicators and bigger charts need. */
  private static final int WARM_UP_DAYS = 70;

  private final HistoryBackfill backfill;
  private final ResearchCandleRepository candles;
  private final ResearchInputs inputs;
  private final InstrumentCatalog instruments;
  private final PastReader reader;
  private final Clock clock;

  /**
   * @param backfill downloads missing candles
   * @param candles stored research candles
   * @param inputs fees, spread, slippage and funding
   * @param instruments tick and contract sizes
   * @param reader rebuilds past reads
   * @param clock time source
   */
  PastMarketLoader(
      HistoryBackfill backfill,
      ResearchCandleRepository candles,
      ResearchInputs inputs,
      InstrumentCatalog instruments,
      PastReader reader,
      Clock clock) {
    this.backfill = backfill;
    this.candles = candles;
    this.inputs = inputs;
    this.instruments = instruments;
    this.reader = reader;
    this.clock = clock;
  }

  /**
   * Loads a market.
   *
   * @param symbol the market
   * @param firstMoment the earliest moment that will be asked about
   * @param progress told what is being loaded, in plain words
   * @return the market up to now
   */
  public PastMarket load(String symbol, Instant firstMoment, Consumer<String> progress) {
    return load(symbol, firstMoment, clock.instant(), progress);
  }

  /**
   * Loads a stretch of a market's past, so an old day does not need everything since in memory.
   *
   * @param symbol the market
   * @param firstMoment the earliest moment that will be asked about
   * @param until the end of the stretch
   * @param progress told what is being loaded, in plain words
   * @return the market up to {@code until}
   */
  public PastMarket load(
      String symbol, Instant firstMoment, Instant until, Consumer<String> progress) {
    Instant now = clock.instant();
    // One day more than the level facts look back, so the first moment has them in full.
    int warmUp = Math.max(WARM_UP_DAYS, reader.levelDays() + 1);
    int days = (int) Duration.between(firstMoment, now).toDays() + 1 + warmUp;
    Instant from = now.minus(Duration.ofDays(days));
    Map<Timeframe, List<Candle>> loaded = new EnumMap<>(Timeframe.class);
    for (Timeframe frame : reader.frames()) {
      backfill.ensure(symbol, frame, days, 0, progress);
      loaded.put(frame, candles.findRange(symbol, frame, from, until));
    }
    log.info(
        "Past market {} loaded from {}: {} five-minute candles",
        symbol,
        from,
        loaded.get(Timeframe.M5).size());
    return new PastMarket(
        instruments.get(symbol),
        new PastCandles(symbol, loaded, until),
        Bars.of(symbol, Timeframe.M5, loaded.get(Timeframe.M5)),
        inputs.costs(symbol, days, progress),
        reader);
  }
}
