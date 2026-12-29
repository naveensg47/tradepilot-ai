package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * How much the safety modes shrink new trades right now (ADR-0127). Sleep mode, Recovery mode, a
 * protected good day and a thin holiday each halve the size, and they stack.
 *
 * <p>Halving the trader's risk setting alone is not enough: the signal asks for a risk of its own
 * (3% by default), so with a setting of 30% the half (15%) still allows the same trade. The share
 * is therefore also taken from what the signal asks for.
 *
 * @param share share of the usual size, above 0 and at most 1
 * @param usualRiskPct the trader's own risk setting, before any safety mode
 */
public record SizeCut(BigDecimal share, BigDecimal usualRiskPct) {

  /** Requires both values and keeps the share in (0, 1]. */
  public SizeCut {
    Objects.requireNonNull(share, "share");
    Objects.requireNonNull(usualRiskPct, "usualRiskPct");
    if (share.signum() <= 0 || share.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("share must be above 0 and at most 1");
    }
  }

  /**
   * The cut for a number of safety modes that are on together.
   *
   * @param modesOn how many modes halve the size now
   * @param usualRiskPct the trader's own risk setting
   * @return a half, a quarter, and so on; the full size when none is on
   */
  static SizeCut halvedBy(int modesOn, BigDecimal usualRiskPct) {
    return new SizeCut(new BigDecimal("0.5").pow(modesOn), usualRiskPct);
  }

  /** Returns {@code true} when at least one safety mode shrinks new trades. */
  public boolean active() {
    return share.compareTo(BigDecimal.ONE) < 0;
  }

  /**
   * The risk a signal may ask for while the cut applies.
   *
   * @param requested risk the signal asks for, percent of equity
   * @return the share of it
   */
  public BigDecimal of(BigDecimal requested) {
    return requested.multiply(share).stripTrailingZeros();
  }
}
