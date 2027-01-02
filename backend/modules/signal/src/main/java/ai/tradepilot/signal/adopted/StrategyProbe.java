package ai.tradepilot.signal.adopted;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.StrategyInForce;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Finds the price at which an adopted strategy would signal when the running candle closes
 * (ADR-0210).
 *
 * <p>Most entry rules cannot be turned around into a price: they compare averages that the closing
 * price itself moves. So the running candle is closed on paper at a row of prices, nearest first,
 * and the same rule that trades live is asked each time. What is shown is therefore what the
 * strategy would really do.
 */
@Component
public class StrategyProbe {

  /** Steps tried on each side of the price; together they reach two usual candles. */
  private static final int STEPS = 20;

  /** Steps in one usual candle. */
  private static final int STEPS_PER_CANDLE = 10;

  /** Candles that make the usual size. */
  private static final int USUAL_CANDLES = 14;

  private final IndicatorCalculator indicators;
  private final RegimeClassifier regimes;

  /**
   * @param indicators indicator calculator
   * @param regimes tells trending, sideways and choppy markets apart
   */
  public StrategyProbe(IndicatorCalculator indicators, RegimeClassifier regimes) {
    this.indicators = indicators;
    this.regimes = regimes;
  }

  /**
   * A signal that is within reach.
   *
   * @param strategy the strategy or playbook part that would signal
   * @param direction buy or sell
   * @param price the closing price, nearest to the price now, at which it signals
   */
  public record Near(AdoptedStrategy strategy, Direction direction, BigDecimal price) {}

  /**
   * The nearest closing price at which the strategy signals.
   *
   * @param inForce the strategy or playbook of one slot
   * @param closed closed candles of its own size, oldest first
   * @param running the candle that is still open, closing at the price now
   * @param tick the market's price step
   * @return the signal, or empty when none is within two usual candles or the history is too short
   */
  public Optional<Near> nearest(
      StrategyInForce inForce, List<Candle> closed, Candle running, BigDecimal tick) {
    if (closed.size() < Math.max(USUAL_CANDLES, indicators.settings().minBars())) {
      return Optional.empty();
    }
    BigDecimal step = usualSize(closed).divide(BigDecimal.valueOf(STEPS_PER_CANDLE));
    if (step.signum() <= 0) {
      return Optional.empty();
    }
    List<Candle> history = new ArrayList<>(closed);
    history.add(running);
    for (int i = 0; i <= STEPS; i++) {
      for (int side = 1; side >= (i == 0 ? 1 : -1); side -= 2) {
        BigDecimal price =
            toTick(running.close().add(step.multiply(BigDecimal.valueOf((long) i * side))), tick);
        if (price.signum() <= 0) {
          continue;
        }
        history.set(history.size() - 1, closingAt(running, price));
        Optional<Near> near = signal(inForce, history, price);
        if (near.isPresent()) {
          return near;
        }
      }
    }
    return Optional.empty();
  }

  /** What the slot would do on these candles, by the same rules as the live check. */
  private Optional<Near> signal(StrategyInForce inForce, List<Candle> history, BigDecimal price) {
    // The entry rule is quick and mostly says no, so it is asked before the slower market reading.
    if (inForce.parts().stream().allMatch(p -> AdoptedStrategyRunner.signal(p, history) == 0)) {
      return Optional.empty();
    }
    IndicatorSeries series = indicators.calculate(history);
    MarketRegime regime = regimes.classify(series).regime();
    if (regime == MarketRegime.CHAOTIC) {
      return Optional.empty();
    }
    return inForce
        .forRegime(PlaybookRegime.ofLabel(regime.name()))
        .flatMap(part -> {
          byte fired = AdoptedStrategyRunner.signal(part, history);
          Direction direction = fired > 0 ? Direction.LONG : Direction.SHORT;
          boolean trades =
              fired != 0
                  && (!part.withTrendOnly() || AdoptedStrategyRunner.withTrend(direction, regime));
          return trades ? Optional.of(new Near(part, direction, price)) : Optional.empty();
        });
  }

  /** The running candle as it would look closing at a price. */
  private static Candle closingAt(Candle c, BigDecimal price) {
    return new Candle(
        c.symbol(),
        c.timeframe(),
        c.openTime(),
        c.open(),
        c.high().max(price),
        c.low().min(price),
        price,
        c.volume());
  }

  /** Average high minus low of the newest candles. */
  private static BigDecimal usualSize(List<Candle> candles) {
    return candles.subList(candles.size() - USUAL_CANDLES, candles.size()).stream()
        .map(c -> c.high().subtract(c.low()))
        .reduce(BigDecimal.ZERO, BigDecimal::add)
        .divide(BigDecimal.valueOf(USUAL_CANDLES), 8, RoundingMode.HALF_UP);
  }

  /** Rounds a price to the tick. */
  private static BigDecimal toTick(BigDecimal price, BigDecimal tick) {
    return price.divide(tick, 0, RoundingMode.HALF_UP).multiply(tick);
  }
}
