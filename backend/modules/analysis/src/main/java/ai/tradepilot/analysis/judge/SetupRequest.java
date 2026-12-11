package ai.tradepilot.analysis.judge;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Everything the setup judge sees for one candle close. The same facts are stored with the
 * decision, so the UI can show exactly what the AI was given.
 *
 * @param symbol instrument symbol
 * @param timeframe candle timeframe
 * @param candleOpenTime open time of the candle that just closed
 * @param regime regime label from code
 * @param indicators indicator values at the closed candle
 * @param derivatives funding and open interest, or {@code null} when unavailable
 * @param recentCandles the last few candles, oldest first, for price action
 * @param news recent headlines and Fear and Greed (ADR-0028); {@code null} becomes "none"
 * @param candidate the plan code rules found (ADR-0029), or {@code null} when the AI judges freely
 * @param priceAction the price action read as plain lines (ADR-0035), or {@code null}
 */
public record SetupRequest(
    String symbol,
    Timeframe timeframe,
    Instant candleOpenTime,
    RegimeAssessment regime,
    IndicatorSnapshot indicators,
    DerivativesStats derivatives,
    List<Candle> recentCandles,
    MarketNews news,
    CodeCandidate candidate,
    String priceAction) {

  /** Validates mandatory fields and copies the candle list. */
  public SetupRequest {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(timeframe, "timeframe");
    Objects.requireNonNull(candleOpenTime, "candleOpenTime");
    Objects.requireNonNull(regime, "regime");
    Objects.requireNonNull(indicators, "indicators");
    recentCandles = List.copyOf(recentCandles);
    news = news == null ? MarketNews.none() : news;
  }

  /**
   * A request without a price action read, for code written before ADR-0035.
   *
   * @param symbol instrument symbol
   * @param timeframe candle timeframe
   * @param candleOpenTime open time of the candle that just closed
   * @param regime regime label from code
   * @param indicators indicator values at the closed candle
   * @param derivatives funding and open interest, or {@code null}
   * @param recentCandles the last few candles, oldest first
   * @param news recent headlines and Fear and Greed
   * @param candidate the plan code rules found, or {@code null}
   */
  public SetupRequest(
      String symbol,
      Timeframe timeframe,
      Instant candleOpenTime,
      RegimeAssessment regime,
      IndicatorSnapshot indicators,
      DerivativesStats derivatives,
      List<Candle> recentCandles,
      MarketNews news,
      CodeCandidate candidate) {
    this(
        symbol,
        timeframe,
        candleOpenTime,
        regime,
        indicators,
        derivatives,
        recentCandles,
        news,
        candidate,
        null);
  }

  /**
   * A request without a code candidate: the AI judges the candle freely.
   *
   * @param symbol instrument symbol
   * @param timeframe candle timeframe
   * @param candleOpenTime open time of the candle that just closed
   * @param regime regime label from code
   * @param indicators indicator values at the closed candle
   * @param derivatives funding and open interest, or {@code null}
   * @param recentCandles the last few candles, oldest first
   * @param news recent headlines and Fear and Greed
   */
  public SetupRequest(
      String symbol,
      Timeframe timeframe,
      Instant candleOpenTime,
      RegimeAssessment regime,
      IndicatorSnapshot indicators,
      DerivativesStats derivatives,
      List<Candle> recentCandles,
      MarketNews news) {
    this(
        symbol,
        timeframe,
        candleOpenTime,
        regime,
        indicators,
        derivatives,
        recentCandles,
        news,
        null);
  }
}
