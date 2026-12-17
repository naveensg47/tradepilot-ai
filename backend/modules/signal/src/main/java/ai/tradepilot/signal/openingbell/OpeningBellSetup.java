package ai.tradepilot.signal.openingbell;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * An opening-bell setup code found at a 5 minute close (ADR-0074), with the plan it suggests. The
 * AI writes the real plan; code's discipline and safety checks still apply to it.
 *
 * @param session the open, for example {@code London open}
 * @param opensAt when the market opened
 * @param kind breakout or fake-out
 * @param direction the trade's side
 * @param rangeHigh opening range high
 * @param rangeLow opening range low
 * @param at close time of the candle that made the setup
 * @param entry suggested entry: that candle's close
 * @param stop suggested stop
 * @param target1 suggested first target
 * @param target2 suggested second target
 */
public record OpeningBellSetup(
    String session,
    Instant opensAt,
    OpeningBellKind kind,
    Direction direction,
    BigDecimal rangeHigh,
    BigDecimal rangeLow,
    Instant at,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target1,
    BigDecimal target2) {

  /** Validates the fields. */
  public OpeningBellSetup {
    Objects.requireNonNull(session, "session");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(rangeHigh, "rangeHigh");
    Objects.requireNonNull(rangeLow, "rangeLow");
  }

  /** The range's height in price points. */
  public BigDecimal height() {
    return rangeHigh.subtract(rangeLow);
  }

  /**
   * A stable name for this setup (IR-19): the same session, open, kind and direction always give
   * the same key, however often the candles are read again, so logs and later stages can tell one
   * setup from a repeat of it.
   *
   * @return for example {@code London open@2026-12-16T08:00:00Z:BREAKOUT:LONG}
   */
  public String key() {
    return session + "@" + opensAt + ":" + kind + ":" + direction;
  }

  /** One plain line for logs and the Autopilot card, for example "Breakout up". */
  public String headline() {
    boolean up = direction == Direction.LONG;
    return switch (kind) {
      case BREAKOUT -> up ? "Breakout up" : "Breakout down";
      case FAKEOUT -> up ? "Fake-out below, back inside" : "Fake-out above, back inside";
    };
  }
}
