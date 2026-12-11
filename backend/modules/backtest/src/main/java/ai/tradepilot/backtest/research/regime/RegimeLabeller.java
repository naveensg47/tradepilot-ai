package ai.tradepilot.backtest.research.regime;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.SignalSettings;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Labels every candle of a research history with the live regime classifier (ADR-0032), so a
 * strategy can be tested on trending, sideways and choppy markets separately.
 *
 * <p>Live, the pipeline loads {@code tradepilot.signal.lookback-bars} candles, so its ATR and
 * band-width percentiles see at most that much history even though the setting asks for 90 days.
 * The labeller caps the percentile window the same way, so a label here is the label the autopilot
 * would have seen live at that candle.
 */
@Component
public class RegimeLabeller {

  private static final Logger log = LoggerFactory.getLogger(RegimeLabeller.class);

  private final IndicatorSettings indicators;
  private final RegimeClassifier classifier;
  private final int liveLookbackBars;

  /**
   * @param indicators live indicator settings
   * @param classifier the live regime classifier
   * @param signals live signal settings (for the lookback)
   */
  @Autowired
  public RegimeLabeller(
      IndicatorSettings indicators, RegimeClassifier classifier, SignalSettings signals) {
    this(indicators, classifier, signals.lookbackBars());
  }

  /**
   * @param indicators live indicator settings
   * @param classifier the live regime classifier
   * @param liveLookbackBars candles the live pipeline loads per analysis
   */
  RegimeLabeller(IndicatorSettings indicators, RegimeClassifier classifier, int liveLookbackBars) {
    this.indicators = indicators;
    this.classifier = classifier;
    this.liveLookbackBars = liveLookbackBars;
  }

  /**
   * Labels candles.
   *
   * @param timeframe candle size
   * @param candles candles, oldest first, without gaps
   * @return one code per candle (see {@link RegimeLabels}); all {@link RegimeLabels#UNKNOWN} when
   *     there are too few candles for the indicators
   */
  public byte[] label(Timeframe timeframe, List<Candle> candles) {
    byte[] out = new byte[candles.size()];
    if (candles.size() < indicators.minBars()) {
      log.debug("Too few {} candles ({}) to label regimes", timeframe.code(), candles.size());
      return out;
    }
    long started = System.nanoTime();
    IndicatorSeries series = new IndicatorCalculator(liveLike(timeframe)).calculate(candles);
    List<RegimeAssessment> labels = classifier.classifyEach(series);
    int[] counts = new int[4];
    for (int i = 1; i < labels.size(); i++) {
      RegimeAssessment a = labels.get(i);
      out[i] = RegimeLabels.code(a == null ? null : a.regime());
      if (a != null) {
        counts[a.regime().ordinal()]++;
      }
    }
    log.info(
        "Labelled {} {} candles in {} ms: trending up {}, down {}, ranging {}, chaotic {}",
        candles.size(),
        timeframe.code(),
        (System.nanoTime() - started) / 1_000_000,
        counts[0],
        counts[1],
        counts[2],
        counts[3]);
    return out;
  }

  /** The live settings with the percentile window capped at what the live lookback holds. */
  private IndicatorSettings liveLike(Timeframe timeframe) {
    Duration held = timeframe.duration().multipliedBy(liveLookbackBars);
    Duration window =
        indicators.percentileWindow().compareTo(held) <= 0 ? indicators.percentileWindow() : held;
    return new IndicatorSettings(
        window,
        indicators.slopeBars(),
        indicators.swingBars(),
        indicators.minBars(),
        indicators.pivotBars());
  }
}
