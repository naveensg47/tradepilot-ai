package ai.tradepilot.execution.manager;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Trade manager settings, bound from {@code tradepilot.trading.manager.*} (ADR-0026).
 *
 * @param enabled run the manager; off leaves trades to their exchange stop and take-profit only
 * @param partialFraction share of the position taken off at target 1 (rounded down; a one-contract
 *     trade only moves its stop)
 * @param breakEvenBufferPct the break-even stop sits this percent beyond the entry, so the fees of
 *     entry and exit are covered
 * @param trailAtrMultiple the trailing stop hangs this many ATRs behind the best price
 * @param minStopGapAtr a moved stop must stay at least this many ATRs from the price, or Delta
 *     would trigger it at once
 * @param timeStopBars close a trade that has not reached target 1 after this many candles
 * @param maxExitAttempts closing orders tried before the manager gives up and leaves the trade to
 *     its stop on the exchange
 * @param target2Fraction share of the contracts still open taken off at target 2 (rounded down; at
 *     least one contract always stays for target 3) (ADR-0041)
 * @param securedTrailAtrMultiple after target 2 the stop trails this many ATRs behind the best
 *     price, closer than before, and never looser than target 1
 * @param pendingGiveUpAfter an order whose answer was lost and that the exchange still does not
 *     know after this long never reached it
 */
@ConfigurationProperties("tradepilot.trading.manager")
public record TradeManagerSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("0.5") BigDecimal partialFraction,
    @DefaultValue("0.1") BigDecimal breakEvenBufferPct,
    @DefaultValue("2.0") BigDecimal trailAtrMultiple,
    @DefaultValue("0.25") BigDecimal minStopGapAtr,
    @DefaultValue("24") int timeStopBars,
    @DefaultValue("3") int maxExitAttempts,
    @DefaultValue("2m") Duration pendingGiveUpAfter,
    @DefaultValue("0.5") BigDecimal target2Fraction,
    @DefaultValue("1.0") BigDecimal securedTrailAtrMultiple) {

  /**
   * The defaults, for tests.
   *
   * @return settings as in {@code application.yml}
   */
  public static TradeManagerSettings defaults() {
    return new TradeManagerSettings(
        true,
        new BigDecimal("0.5"),
        new BigDecimal("0.1"),
        new BigDecimal("2.0"),
        new BigDecimal("0.25"),
        24,
        3,
        Duration.ofMinutes(2),
        new BigDecimal("0.5"),
        new BigDecimal("1.0"));
  }
}
