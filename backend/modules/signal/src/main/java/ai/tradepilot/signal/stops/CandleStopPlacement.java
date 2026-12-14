package ai.tradepilot.signal.stops;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.decision.StopPlacement;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * {@link StopPlacement} from the stored entry-chart candles (ADR-0060): reads the latest candles of
 * the AI's base candle size and applies {@link StopGuard}. A failed read keeps the planned stop, so
 * the guard can never block a trade.
 */
@Component
public class CandleStopPlacement implements StopPlacement {

  private static final Logger log = LoggerFactory.getLogger(CandleStopPlacement.class);

  private final StopGuardSettings settings;
  private final CandleRepository candles;
  private final Timeframe timeframe;
  private final Clock clock;

  /**
   * @param settings buffer, cap and round numbers
   * @param candles stored candles
   * @param aiLed the AI's entry chart size
   * @param clock time source
   */
  public CandleStopPlacement(
      StopGuardSettings settings, CandleRepository candles, AiLedSettings aiLed, Clock clock) {
    this.settings = settings;
    this.candles = candles;
    this.timeframe = aiLed.base();
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public Placed place(String symbol, Direction direction, double entry, double stop, double atr) {
    if (!settings.enabled()) {
      return new Placed(stop, null);
    }
    try {
      List<Candle> recent =
          candles.findLatest(symbol, timeframe, clock.instant(), settings.lookback());
      Placed placed =
          StopGuard.place(
              direction, entry, stop, atr, recent, settings.roundStepOf(symbol), settings);
      if (placed.moved()) {
        log.info("Stop guard {} {}: {}", symbol, direction, placed.why());
      } else {
        log.debug("Stop guard {} {}: stop {} kept", symbol, direction, stop);
      }
      return placed;
    } catch (RuntimeException e) {
      log.warn("Stop guard {} skipped: {}", symbol, e.getMessage());
      return new Placed(stop, null);
    }
  }
}
