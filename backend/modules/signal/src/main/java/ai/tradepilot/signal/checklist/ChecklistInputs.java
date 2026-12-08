package ai.tradepilot.signal.checklist;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Everything the checklist reads, already known when the signal is made. No I/O happens while
 * scoring, so the same score is reproduced in backtests and the what-if report.
 *
 * @param direction long or short
 * @param regime regime label from code
 * @param rewardToRisk reward to the opposing swing level divided by risk
 * @param conviction AI conviction 1-5
 * @param indicators indicators at the signal candle
 * @param derivatives funding and open interest, {@code null} when the exchange did not answer
 * @param closeNow close of the signal candle
 * @param closeBefore close four candles earlier, {@code null} when not stored
 * @param nextHighImpactEvent title of the first high-impact event in the next two hours, {@code
 *     null} when there is none
 */
public record ChecklistInputs(
    Direction direction,
    MarketRegime regime,
    BigDecimal rewardToRisk,
    int conviction,
    IndicatorSnapshot indicators,
    DerivativesStats derivatives,
    BigDecimal closeNow,
    BigDecimal closeBefore,
    String nextHighImpactEvent) {

  /** Requires the fields every signal has. */
  public ChecklistInputs {
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(rewardToRisk, "rewardToRisk");
    Objects.requireNonNull(indicators, "indicators");
    Objects.requireNonNull(closeNow, "closeNow");
  }
}
