package ai.tradepilot.common.strategy;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * A strategy the trader picked from a strategy search to use for one instrument and trading style
 * (Phase 3c, ADR-0030). Live code may read it to prefer its setup family, candle size and stop and
 * target distances over the style's defaults.
 *
 * @param id adoption id
 * @param symbol instrument, for example {@code BTCUSD}
 * @param style trading style it serves
 * @param family setup family
 * @param timeframe signal candle size
 * @param params the family's parameters, for example {@code fast=9, slow=21}
 * @param stopPoints stop distance from the entry, in price points
 * @param targetPoints target distance from the entry, in price points
 * @param breakEvenAtR move the stop to the entry once the trade is this many R in profit; zero
 *     means never
 * @param timeStopBars close the trade after this many candles if neither stop nor target was hit
 * @param candidateId the search result it came from (stable fingerprint of all the above)
 * @param adoptedAt when the trader adopted it
 */
public record AdoptedStrategy(
    long id,
    String symbol,
    TradingStyle style,
    SetupFamily family,
    Timeframe timeframe,
    Map<String, Integer> params,
    BigDecimal stopPoints,
    BigDecimal targetPoints,
    BigDecimal breakEvenAtR,
    int timeStopBars,
    String candidateId,
    Instant adoptedAt) {

  /** Rejects missing values and copies the parameters. */
  public AdoptedStrategy {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(style, "style");
    Objects.requireNonNull(family, "family");
    Objects.requireNonNull(timeframe, "timeframe");
    Objects.requireNonNull(stopPoints, "stopPoints");
    Objects.requireNonNull(targetPoints, "targetPoints");
    Objects.requireNonNull(breakEvenAtR, "breakEvenAtR");
    params = params == null ? Map.of() : Map.copyOf(params);
  }
}
