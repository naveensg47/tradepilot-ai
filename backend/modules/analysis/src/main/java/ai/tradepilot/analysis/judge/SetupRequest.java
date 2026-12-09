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
 */
public record SetupRequest(
    String symbol,
    Timeframe timeframe,
    Instant candleOpenTime,
    RegimeAssessment regime,
    IndicatorSnapshot indicators,
    DerivativesStats derivatives,
    List<Candle> recentCandles,
    MarketNews news) {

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
}
