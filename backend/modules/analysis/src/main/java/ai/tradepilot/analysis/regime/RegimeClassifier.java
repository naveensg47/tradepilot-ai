package ai.tradepilot.analysis.regime;

import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Labels the market trending up, trending down, ranging or chaotic, by code (ADR-0015).
 *
 * <p>Rules, in order, at each candle:
 *
 * <ol>
 *   <li><b>Chaotic</b> on a shock: ATR% at or above its 95th percentile of ~90 days, a candle range
 *       of 3+ ATRs, or a gap of 1+ ATR. It stays chaotic for a short cooldown and until ATR% falls
 *       below the 90th percentile.
 *   <li><b>Trending</b> when ADX ≥ 25 and the EMA 50 slopes clearly up or down.
 *   <li><b>Ranging</b> when ADX &lt; 20 and the Bollinger bands are narrow.
 *   <li>Otherwise the <b>previous label holds</b> (hysteresis), so the label does not flicker
 *       between thresholds.
 * </ol>
 *
 * <p>The label is computed by replaying the last {@code walkBars} candles through these rules, so
 * the result depends only on candles: repeatable, explainable and backtestable. Claude gets it as
 * context and cannot override it.
 */
@Component
public class RegimeClassifier {

  private static final Logger log = LoggerFactory.getLogger(RegimeClassifier.class);

  private final RegimeSettings settings;

  /**
   * @param settings thresholds
   */
  public RegimeClassifier(RegimeSettings settings) {
    this.settings = settings;
  }

  /**
   * Classifies the newest candle of a series.
   *
   * @param series indicators over the candle history
   * @return the label at the newest candle and why
   */
  public RegimeAssessment classify(IndicatorSeries series) {
    int last = series.lastIndex();
    int start = Math.max(1, last - settings.walkBars() + 1);
    List<RegimeAssessment> walked = walk(series, start, last);
    RegimeAssessment latest = walked.getLast();
    log.debug(
        "Regime {} for {} bar(s): {}", latest.regime(), latest.barsInRegime(), latest.reason());
    return latest;
  }

  /**
   * Classifies every candle of a series in one pass, for studies over history (ADR-0025). The label
   * at index {@code i} only uses candles up to {@code i}, so a replay never looks ahead.
   *
   * @param series indicators over the candle history
   * @return one assessment per candle; index 0 has none and is {@code null}
   */
  public List<RegimeAssessment> classifyEach(IndicatorSeries series) {
    List<RegimeAssessment> all = new ArrayList<>(series.size());
    all.add(null);
    if (series.size() > 1) {
      all.addAll(walk(series, 1, series.lastIndex()));
    }
    return all;
  }

  /**
   * Applies the shock, trend, range and hysteresis rules from {@code start} to {@code end}.
   *
   * @return one assessment per candle in {@code [start, end]}
   */
  private List<RegimeAssessment> walk(IndicatorSeries series, int start, int end) {
    List<RegimeAssessment> out = new ArrayList<>(end - start + 1);
    int last = end;
    MarketRegime current = null;
    String reason = "";
    int barsInRegime = 0;
    int barsSinceShock = Integer.MAX_VALUE;

    for (int i = start; i <= last; i++) {
      IndicatorSnapshot s = series.snapshotAt(i);
      String shock = shockReason(s);
      MarketRegime next;
      if (shock != null) {
        barsSinceShock = 0;
        next = MarketRegime.CHAOTIC;
        reason = shock;
      } else {
        barsSinceShock = barsSinceShock == Integer.MAX_VALUE ? barsSinceShock : barsSinceShock + 1;
        Labelled labelled = classifyCalm(s, current, barsSinceShock);
        next = labelled.regime();
        reason = labelled.reason();
      }
      barsInRegime = next == current ? barsInRegime + 1 : 1;
      current = next;
      out.add(new RegimeAssessment(current, reason, barsInRegime));
    }
    return out;
  }

  /** Returns why a candle is a volatility shock, or {@code null} when it is not. */
  private String shockReason(IndicatorSnapshot s) {
    if (s.atrPercentile() >= settings.chaoticAtrPercentile()) {
      return fmt(
          "ATR %.2f%% of price is at the %.0fth percentile of 90 days (shock at >= %.0f)",
          s.atrPct(), s.atrPercentile(), settings.chaoticAtrPercentile());
    }
    if (s.rangeAtr() >= settings.shockRangeAtr()) {
      return fmt(
          "candle range of %.1f ATR (shock at >= %.1f)", s.rangeAtr(), settings.shockRangeAtr());
    }
    if (s.gapAtr() >= settings.gapAtr()) {
      return fmt("price gap of %.1f ATR (shock at >= %.1f)", s.gapAtr(), settings.gapAtr());
    }
    return null;
  }

  /** Applies the trend, range and hysteresis rules to a candle without a shock. */
  private Labelled classifyCalm(IndicatorSnapshot s, MarketRegime previous, int barsSinceShock) {
    if (previous == MarketRegime.CHAOTIC
        && (barsSinceShock < settings.chaoticCooldownBars()
            || s.atrPercentile() >= settings.chaoticExitPercentile())) {
      return new Labelled(
          MarketRegime.CHAOTIC,
          fmt(
              "still calming down: %d candle(s) since the shock, ATR at the %.0fth percentile",
              barsSinceShock, s.atrPercentile()));
    }
    boolean rising = s.ema50SlopePct() >= settings.minSlopePct();
    boolean falling = s.ema50SlopePct() <= -settings.minSlopePct();
    if (s.adx14() >= settings.adxTrend() && (rising || falling)) {
      return new Labelled(
          rising ? MarketRegime.TRENDING_UP : MarketRegime.TRENDING_DOWN,
          fmt(
              "ADX %.1f >= %.0f and EMA 50 %s %.2f%% over the slope window",
              s.adx14(), settings.adxTrend(), rising ? "rising" : "falling", s.ema50SlopePct()));
    }
    if (s.adx14() < settings.adxRange()
        && s.bbWidthPercentile() <= settings.narrowBandPercentile()) {
      return new Labelled(
          MarketRegime.RANGING,
          fmt(
              "ADX %.1f < %.0f and Bollinger width at the %.0fth percentile (narrow)",
              s.adx14(), settings.adxRange(), s.bbWidthPercentile()));
    }
    if (previous != null && previous != MarketRegime.CHAOTIC) {
      return new Labelled(
          previous,
          fmt(
              "between thresholds (ADX %.1f, EMA 50 slope %.2f%%), previous label kept",
              s.adx14(), s.ema50SlopePct()));
    }
    // No usable previous label: lean on the direction if there is some trend strength.
    if (s.adx14() >= settings.adxRange() && (rising || falling)) {
      return new Labelled(
          rising ? MarketRegime.TRENDING_UP : MarketRegime.TRENDING_DOWN,
          fmt(
              "ADX %.1f with EMA 50 slope %.2f%% (no previous label)",
              s.adx14(), s.ema50SlopePct()));
    }
    return new Labelled(
        MarketRegime.RANGING, fmt("no clear trend (ADX %.1f), no previous label", s.adx14()));
  }

  /** Formats a reason with a fixed locale so decimals always use a dot. */
  private static String fmt(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }

  /** A label with its reason. */
  private record Labelled(MarketRegime regime, String reason) {}
}
