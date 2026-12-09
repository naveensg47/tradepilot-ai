package ai.tradepilot.backtest;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Backtest settings, under {@code tradepilot.backtest} (ADR-0027).
 *
 * @param makerFeePct fee on an entry limit order that rests on the book, percent of notional
 * @param takerFeePct fee on stops, take-profit and market exits, percent of notional
 * @param feeTaxPct tax charged on top of fees (18% GST on Delta India), percent of the fee
 * @param slippageTicks ticks lost on every stop and market exit
 * @param defaultDays days replayed when the request names none
 * @param maxDays longest range allowed; stored history is set by {@code
 *     tradepilot.marketdata.backfill-days}
 * @param keepRuns runs kept per account; older ones are deleted when a new run is saved
 */
@ConfigurationProperties("tradepilot.backtest")
public record BacktestSettings(
    @DefaultValue("0.02") BigDecimal makerFeePct,
    @DefaultValue("0.05") BigDecimal takerFeePct,
    @DefaultValue("18") BigDecimal feeTaxPct,
    @DefaultValue("1") int slippageTicks,
    @DefaultValue("90") int defaultDays,
    @DefaultValue("365") int maxDays,
    @DefaultValue("50") int keepRuns) {

  /**
   * The defaults, for tests.
   *
   * @return settings as in {@code application.yml}
   */
  public static BacktestSettings defaults() {
    return new BacktestSettings(
        new BigDecimal("0.02"), new BigDecimal("0.05"), new BigDecimal("18"), 1, 90, 365, 50);
  }
}
