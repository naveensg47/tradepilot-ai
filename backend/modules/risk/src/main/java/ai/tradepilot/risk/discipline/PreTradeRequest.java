package ai.tradepilot.risk.discipline;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * A trade about to be sent, as the gate needs to see it.
 *
 * @param symbol instrument
 * @param direction long or short
 * @param checklistScore the signal's checklist score; {@code null} when it has none (fails the
 *     minimum-score rule)
 * @param candleCloseTime close of the candle the decision was made on (decision freshness)
 * @param requestedRiskPct risk the plan was sized for, in percent of equity
 */
public record PreTradeRequest(
    String symbol,
    Direction direction,
    Integer checklistScore,
    Instant candleCloseTime,
    BigDecimal requestedRiskPct) {

  /** Requires every field but the score. */
  public PreTradeRequest {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(candleCloseTime, "candleCloseTime");
    Objects.requireNonNull(requestedRiskPct, "requestedRiskPct");
  }
}
