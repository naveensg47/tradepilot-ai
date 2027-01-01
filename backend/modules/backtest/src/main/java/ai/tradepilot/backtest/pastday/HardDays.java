package ai.tradepilot.backtest.pastday;

import ai.tradepilot.common.domain.HardDay;
import java.math.BigDecimal;
import java.util.List;

/**
 * The hardest days of a market and what the account puts at risk (ADR-0204).
 *
 * @param days the hardest first
 * @param stakes the account's limits, or {@code null} when trades have a fixed size
 */
public record HardDays(List<HardDay> days, Stakes stakes) {

  /** Copies the days. */
  public HardDays {
    days = List.copyOf(days);
  }

  /**
   * The account's own limits.
   *
   * @param riskPct most of the account one trade can lose, in percent
   * @param dailyLossPct loss of a day after which no new trade is opened, in percent
   */
  public record Stakes(BigDecimal riskPct, BigDecimal dailyLossPct) {}
}
