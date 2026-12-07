package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Derivatives market context for one perpetual contract: what leveraged traders are paying and how
 * much money is positioned. Fields are {@code null} when the exchange does not report them.
 *
 * <p>Why it matters for a trade decision: a strongly positive funding rate means longs are crowded
 * and pay shorts, which often precedes a squeeze lower; rising open interest with rising price
 * means new money supports the move, while falling open interest means positions are closing.
 *
 * @param symbol instrument symbol
 * @param fundingRatePct current funding rate in percent per funding interval, as reported by the
 *     exchange (for example {@code 0.01} means 0.01%)
 * @param openInterestContracts open interest in contracts
 * @param openInterestUsd open interest valued in US dollars
 * @param openInterestChangeUsd6h change of open interest in US dollars over the last 6 hours
 * @param markPrice mark price at the time of the snapshot
 * @param timestamp exchange time of the snapshot
 */
public record DerivativesStats(
    String symbol,
    BigDecimal fundingRatePct,
    BigDecimal openInterestContracts,
    BigDecimal openInterestUsd,
    BigDecimal openInterestChangeUsd6h,
    BigDecimal markPrice,
    Instant timestamp) {

  /** Validates the mandatory symbol. */
  public DerivativesStats {
    Objects.requireNonNull(symbol, "symbol");
  }
}
