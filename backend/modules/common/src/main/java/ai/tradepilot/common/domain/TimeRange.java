package ai.tradepilot.common.domain;

import java.time.Instant;

/**
 * A stretch of time to filter a list by (ADR-0117): from a moment, up to but not including another.
 * Either end may be open. The caller turns a calendar day into instants, so nothing below the
 * screen needs to know the trader's time zone.
 *
 * @param from earliest moment, inclusive, or {@code null} for no start
 * @param to first moment after the range, exclusive, or {@code null} for no end
 */
public record TimeRange(Instant from, Instant to) {

  /** Every moment: no filter. */
  public static final TimeRange ANY = new TimeRange(null, null);

  /** Rejects a range that ends before, or as, it starts. */
  public TimeRange {
    if (from != null && to != null && !from.isBefore(to)) {
      throw new IllegalArgumentException("from must be before to");
    }
  }

  /**
   * Whether a moment is inside the range.
   *
   * @param at the moment
   * @return true from {@link #from()} until just before {@link #to()}
   */
  public boolean contains(Instant at) {
    return (from == null || !at.isBefore(from)) && (to == null || at.isBefore(to));
  }
}
