package ai.tradepilot.risk.quiet;

import java.time.LocalTime;
import java.util.Objects;

/**
 * One market holiday (ADR-0119).
 *
 * @param name what traders call it, for example {@code Christmas Day}
 * @param kind how quiet the day is
 * @param goldClosed {@code true} when the real gold market has no session at all that day
 * @param goldCloseTime New York time the real gold market closes for the day when it closes early,
 *     {@code null} when it closes at its usual time (or has no session)
 */
public record MarketHoliday(String name, Kind kind, boolean goldClosed, LocalTime goldCloseTime) {

  /** Requires a name and a kind. */
  public MarketHoliday {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(kind, "kind");
  }

  /** How quiet a holiday is. */
  public enum Kind {
    /** Nearly nobody trades, on any market: Christmas Day and New Year's Day. */
    SHUT,
    /** Markets move, but thin and jumpy, for example Christmas Eve. */
    THIN
  }
}
