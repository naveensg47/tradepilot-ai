package ai.tradepilot.signal.priceaction;

import ai.tradepilot.analysis.priceaction.MarketStructure;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads price action for one decision (ADR-0035): the style's candles that the pipeline already
 * loaded, plus the structure of one bigger size from the stored candles closed by then.
 */
@Component
public class PriceActionAnalyst {

  private static final Logger log = LoggerFactory.getLogger(PriceActionAnalyst.class);

  private final PriceActionReader reader;
  private final CandleRepository candles;
  private final PriceActionSettings settings;

  /**
   * @param reader the chart reader
   * @param candles stored candles, for the bigger size
   * @param settings price action settings
   */
  public PriceActionAnalyst(
      PriceActionReader reader, CandleRepository candles, PriceActionSettings settings) {
    this.reader = reader;
    this.candles = candles;
    this.settings = settings;
  }

  /** Returns the settings. */
  public PriceActionSettings settings() {
    return settings;
  }

  /**
   * Reads the chart at the last candle of {@code history}. The bigger size only counts candles
   * closed by {@code closeTime}.
   *
   * @param symbol instrument
   * @param history closed candles of the style's size, oldest first
   * @param closeTime close time of the last candle
   * @return the snapshot, or empty when switched off
   */
  public Optional<PriceActionSnapshot> read(
      String symbol, List<Candle> history, Instant closeTime) {
    if (!settings.enabled()) {
      return Optional.empty();
    }
    List<Candle> tail =
        history.subList(Math.max(0, history.size() - settings.candles()), history.size());
    MarketStructure higher = null;
    try {
      List<Candle> big =
          candles.findLatest(
              symbol,
              settings.higher(),
              settings.higher().floor(closeTime),
              settings.higherCandles());
      higher = reader.structureOf(big);
    } catch (RuntimeException e) {
      log.warn(
          "{} {} candles unavailable for price action: {}",
          symbol,
          settings.higherTimeframe(),
          e.getMessage());
    }
    PriceActionSnapshot snapshot =
        PriceActionSnapshot.of(reader.read(tail), settings.higherTimeframe(), higher);
    log.debug("{} price action: {}", symbol, snapshot);
    return Optional.of(snapshot);
  }
}
