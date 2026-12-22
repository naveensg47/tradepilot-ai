package ai.tradepilot.signal.stops;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.decision.CostFloor;
import ai.tradepilot.signal.decision.StopFloor;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The closest stop allowed now (ADR-0118): the larger of the room a normal pullback needs, measured
 * on the 15 minute chart, and the distance the trading costs need. Price often goes sideways or
 * retests the level before the real move, and a stop sized on 5 minute candles sits inside that. A
 * failed candle read leaves the cost floor alone, so it can never block a trade.
 */
@Component
public class TradeStopFloor implements StopFloor {

  private static final Logger log = LoggerFactory.getLogger(TradeStopFloor.class);

  private final PullbackSettings settings;
  private final CandleRepository candles;
  private final IndicatorCalculator indicators;
  private final ObjectProvider<CostFloor> costs;
  private final Clock clock;

  /**
   * Creates the floor.
   *
   * @param settings the candle size and multiple of a normal pullback
   * @param candles stored candles
   * @param indicators the ATR calculation used everywhere else
   * @param costs the cost floor, when the execution module provides one
   * @param clock time source
   */
  public TradeStopFloor(
      PullbackSettings settings,
      CandleRepository candles,
      IndicatorCalculator indicators,
      ObjectProvider<CostFloor> costs,
      Clock clock) {
    this.settings = settings;
    this.candles = candles;
    this.indicators = indicators;
    this.costs = costs;
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal minStopPoints(String symbol, BigDecimal entry) {
    CostFloor cost = costs.getIfAvailable();
    BigDecimal costPoints = cost == null ? BigDecimal.ZERO : cost.minStopPoints(symbol, entry);
    return costPoints.max(pullback(symbol));
  }

  /** The room a normal pullback needs now, or zero when switched off or unknown. */
  private BigDecimal pullback(String symbol) {
    if (settings.atrMultiple() == 0) {
      return BigDecimal.ZERO;
    }
    try {
      Timeframe frame = settings.candleSize();
      int needed = indicators.settings().minBars();
      List<Candle> history =
          candles.findLatest(symbol, frame, frame.floor(clock.instant()), needed);
      if (history.size() < needed) {
        log.debug("{}: too few {} candles for the pullback room", symbol, frame.code());
        return BigDecimal.ZERO;
      }
      double atr = indicators.calculate(history).snapshotAt(history.size() - 1).atr14();
      return atr > 0
          ? BigDecimal.valueOf(atr * settings.atrMultiple()).setScale(8, RoundingMode.HALF_UP)
          : BigDecimal.ZERO;
    } catch (RuntimeException e) {
      log.warn("Pullback room of {} unknown, using the cost floor: {}", symbol, e.getMessage());
      return BigDecimal.ZERO;
    }
  }
}
