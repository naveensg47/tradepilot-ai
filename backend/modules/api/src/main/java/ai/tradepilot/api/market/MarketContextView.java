package ai.tradepilot.api.market;

import ai.tradepilot.common.domain.DerivativesStats;
import java.time.Instant;

/**
 * JSON shape of funding rate and open interest, the same context the AI receives.
 *
 * @param symbol instrument symbol
 * @param available {@code false} when the exchange did not answer; other fields are then null
 * @param fundingRatePct funding rate in percent per funding interval
 * @param openInterestContracts open interest in contracts
 * @param openInterestUsd open interest in US dollars
 * @param openInterestChangeUsd6h change of open interest over 6 hours in US dollars
 * @param timestamp exchange time of the snapshot
 */
public record MarketContextView(
    String symbol,
    boolean available,
    String fundingRatePct,
    String openInterestContracts,
    String openInterestUsd,
    String openInterestChangeUsd6h,
    Instant timestamp) {

  /** Converts statistics; {@code null} means unavailable. */
  public static MarketContextView from(String symbol, DerivativesStats d) {
    if (d == null) {
      return new MarketContextView(symbol, false, null, null, null, null, null);
    }
    return new MarketContextView(
        symbol,
        true,
        Decimals.text(d.fundingRatePct()),
        Decimals.text(d.openInterestContracts()),
        Decimals.text(d.openInterestUsd()),
        Decimals.text(d.openInterestChangeUsd6h()),
        d.timestamp());
  }
}
