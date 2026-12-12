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
 * @param brief when the AI reads the market itself (ADR-0037): the trader's limits for its own plan
 *     (minimum first target, stop range, costs) as plain lines; {@code null} when the AI only
 *     confirms or rejects a code candidate
 * @param marketInputs live market inputs (ADR-0047): order book liquidity, the dollar, yields,
 *     crude and high-impact news alerts, as plain lines; {@code null} or blank for none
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
    String priceAction,
    String brief,
    String marketInputs) {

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
   * A request without live market inputs (before ADR-0047).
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
   * @param priceAction the price action read, or {@code null}
   * @param brief the trader's limits for the AI's own plan, or {@code null}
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
      CodeCandidate candidate,
      String priceAction,
      String brief) {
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
        priceAction,
        brief,
        null);
  }

  /**
   * The same request with live market inputs added (ADR-0047).
   *
   * @param inputs the lines, or {@code null}
   * @return a copy carrying them
   */
  public SetupRequest withMarketInputs(String inputs) {
    return new SetupRequest(
        symbol,
        timeframe,
        candleOpenTime,
        regime,
        indicators,
        derivatives,
        recentCandles,
        news,
        candidate,
        priceAction,
        brief,
        inputs);
  }

  /**
   * A request without a brief: the AI confirms or rejects a code candidate (ADR-0035).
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
   * @param priceAction the price action read, or {@code null}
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
      CodeCandidate candidate,
      String priceAction) {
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
        priceAction,
        null,
        null);
  }

  /**
   * {@code true} when the AI reads the market itself and plans its own trade (ADR-0037).
   *
   * @return whether a brief is present and no code candidate
   */
  public boolean aiLed() {
    return candidate == null && brief != null && !brief.isBlank();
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
