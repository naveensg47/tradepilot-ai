package ai.tradepilot.api.research;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * A strategy in use for one instrument and style.
 *
 * @param id adoption id
 * @param symbol instrument
 * @param style trading style
 * @param family setup family
 * @param timeframe candle size code
 * @param params family parameters
 * @param stopPoints stop distance, points
 * @param targetPoints target distance, points
 * @param breakEvenAtR profit in R that moves the stop to the entry; zero for never
 * @param timeStopBars candles a trade may stay open
 * @param candidateId the search result it came from
 * @param adoptedAt when it was adopted
 */
public record AdoptedStrategyView(
    long id,
    String symbol,
    TradingStyle style,
    SetupFamily family,
    String timeframe,
    Map<String, Integer> params,
    BigDecimal stopPoints,
    BigDecimal targetPoints,
    BigDecimal breakEvenAtR,
    int timeStopBars,
    String candidateId,
    Instant adoptedAt) {

  /**
   * Builds the view.
   *
   * @param a an adoption
   * @return the view
   */
  public static AdoptedStrategyView from(AdoptedStrategy a) {
    return new AdoptedStrategyView(
        a.id(),
        a.symbol(),
        a.style(),
        a.family(),
        a.timeframe().code(),
        a.params(),
        a.stopPoints(),
        a.targetPoints(),
        a.breakEvenAtR(),
        a.timeStopBars(),
        a.candidateId(),
        a.adoptedAt());
  }
}
