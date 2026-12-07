package ai.tradepilot.analysis.regime;

/**
 * The regime label at the newest candle, with the reason in plain words so the UI and the AI see
 * exactly why the code chose it.
 *
 * @param regime the label
 * @param reason the rule that produced or kept the label, with the numbers
 * @param barsInRegime how many consecutive candles have carried this label (up to the walk length)
 */
public record RegimeAssessment(MarketRegime regime, String reason, int barsInRegime) {}
