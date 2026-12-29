package ai.tradepilot.risk.results;

import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * How one closed trade ended, for sizing by recent results (ADR-0138).
 *
 * @param style scalp, intraday or swing; {@code null} for trades made before each trade had a type
 *     (ADR-0114)
 * @param resultR profit after fees as a multiple of the money risked: -1 is a full loss. Measured
 *     per unit of risk, so results at half size count as much as results at full size
 */
public record TradeResult(TradingStyle style, BigDecimal resultR) {

  /** Requires the result. */
  public TradeResult {
    Objects.requireNonNull(resultR, "resultR");
  }
}
