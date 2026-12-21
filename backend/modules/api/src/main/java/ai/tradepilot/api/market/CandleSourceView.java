package ai.tradepilot.api.market;

import ai.tradepilot.marketdata.AnalysisCandlesSettings;

/**
 * JSON shape of where chart candles come from (R18, U03, ADR-0112).
 *
 * @param source {@code REAL_MARKET} or {@code EXCHANGE}
 * @param label plain words for the chart, for example "Delta real market"
 */
public record CandleSourceView(String source, String label) {

  /**
   * Converts the configured source.
   *
   * @param source the analysis candle source
   * @return the view
   */
  public static CandleSourceView from(AnalysisCandlesSettings.Source source) {
    return new CandleSourceView(
        source.name(),
        source == AnalysisCandlesSettings.Source.REAL_MARKET
            ? "Delta real market"
            : "Your trading account's exchange");
  }
}
