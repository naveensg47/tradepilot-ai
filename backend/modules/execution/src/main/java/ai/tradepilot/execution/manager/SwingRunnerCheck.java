package ai.tradepilot.execution.manager;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.priceaction.Structure;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.risk.quiet.QuietMarkets;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.filter.BigPictureReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Decides whether the last part of a scalp may run on as a swing (ADR-0121): the 1 hour and 4 hour
 * charts must strongly agree with the trade. That means both trends point the trade's way (the "Big
 * picture" badge) and neither chart's highs and lows step the other way. Anything unknown or
 * unreadable counts as no.
 */
@Component
public class SwingRunnerCheck {

  private static final Logger log = LoggerFactory.getLogger(SwingRunnerCheck.class);

  /** The chart the swing is managed on. */
  static final Timeframe FRAME = Timeframe.H1;

  private static final List<Timeframe> CHARTS = List.of(Timeframe.H1, Timeframe.H4);

  private final QuietMarkets switches;
  private final BigPictureReader bigPicture;
  private final CandleRepository candles;
  private final PriceActionReader structure;
  private final IndicatorCalculator indicators;
  private final SwingRunnerSettings settings;

  /**
   * @param switches the trader's switch
   * @param bigPicture 1 hour and 4 hour trends
   * @param candles stored closed candles
   * @param structure reads a chart's highs and lows
   * @param indicators works out the 1 hour ATR
   * @param settings the swing's target distance
   */
  public SwingRunnerCheck(
      QuietMarkets switches,
      BigPictureReader bigPicture,
      CandleRepository candles,
      PriceActionReader structure,
      IndicatorCalculator indicators,
      SwingRunnerSettings settings) {
    this.switches = switches;
    this.bigPicture = bigPicture;
    this.candles = candles;
    this.structure = structure;
    this.indicators = indicators;
    this.settings = settings;
  }

  /**
   * How the swing is run.
   *
   * @param atr ATR of the 1 hour chart; the stop trails on it
   * @param targetDistance distance of the new final target from the price now
   * @param why the charts' agreement in a few words, for example {@code 1h up, 4h up}
   */
  public record Runner(BigDecimal atr, BigDecimal targetDistance, String why) {}

  /**
   * Whether a scalp that reached target 2 may run on.
   *
   * @param symbol instrument
   * @param direction the trade's side
   * @param at now
   * @return how to run it, or empty to keep the scalp's own plan
   */
  public Optional<Runner> check(String symbol, Direction direction, Instant at) {
    if (!switches.settings().scalpToSwing()) {
      return Optional.empty();
    }
    try {
      BigPicture picture = bigPicture.read(symbol, at);
      if (!picture.agrees(direction)) {
        log.info("{} scalp stays a scalp: bigger charts read {}", symbol, picture.plain());
        return Optional.empty();
      }
      Structure against = direction == Direction.LONG ? Structure.DOWN : Structure.UP;
      List<Candle> hourly = List.of();
      for (Timeframe chart : CHARTS) {
        List<Candle> closed =
            candles.findLatest(symbol, chart, chart.floor(at), indicators.settings().minBars());
        if (structure.structureOf(closed).trend() == against) {
          log.info(
              "{} scalp stays a scalp: {} highs and lows go the other way", symbol, chart.code());
          return Optional.empty();
        }
        if (chart == FRAME) {
          hourly = closed;
        }
      }
      if (hourly.size() < indicators.settings().minBars()) {
        log.info("{} scalp stays a scalp: only {} hourly candles", symbol, hourly.size());
        return Optional.empty();
      }
      IndicatorSeries series = indicators.calculate(hourly);
      double range = series.snapshotAt(series.lastIndex()).atr14();
      if (!Double.isFinite(range) || range <= 0) {
        return Optional.empty();
      }
      BigDecimal atr = BigDecimal.valueOf(range).setScale(8, RoundingMode.HALF_UP);
      return Optional.of(new Runner(atr, atr.multiply(settings.targetAtr()), picture.plain()));
    } catch (RuntimeException e) {
      log.warn("{} scalp stays a scalp: bigger charts unreadable: {}", symbol, e.getMessage());
      return Optional.empty();
    }
  }
}
