package ai.tradepilot.api.insights;

import ai.tradepilot.execution.precheck.PreTradeCheck;
import java.util.List;

/**
 * What the safety checks said about a signal for the signed-in account, so AI Insights can say why
 * an idea was not traded (ADR-0020, amendment 2). The words for each code are the screen's.
 *
 * @param allowed {@code true} when nothing stopped it
 * @param mode where allowed trades went at that moment: PAPER (practice only) or EXCHANGE
 * @param vetoes code of every rule that stopped it, for example ALREADY_IN_TRADE
 */
public record DecisionCheckView(boolean allowed, String mode, List<String> vetoes) {

  /**
   * Converts a check.
   *
   * @param c the check
   * @return the view
   */
  static DecisionCheckView from(PreTradeCheck c) {
    return new DecisionCheckView(
        c.allowed(),
        c.tradingMode().name(),
        c.vetoes().stream().map(v -> v.code().name()).toList());
  }
}
