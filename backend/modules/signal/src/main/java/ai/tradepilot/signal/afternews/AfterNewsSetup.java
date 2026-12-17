package ai.tradepilot.signal.afternews;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * An after-the-news setup code found at a 5 minute close (ADR-0078), with the plan it suggests.
 * The AI writes the real plan; the trader's discipline limits, including the pause after big news,
 * still apply to it.
 *
 * @param event the release, for example {@code US CPI}
 * @param releasedAt when the news came out
 * @param kind follow-through or reversal
 * @param direction the trade's side
 * @param spikeHigh the spike candle's high
 * @param spikeLow the spike candle's low
 * @param spikeUp {@code true} when the spike candle closed up
 * @param at close time of the candle that made the setup
 * @param entry suggested entry: that candle's close
 * @param stop suggested stop
 * @param target1 suggested first target
 * @param target2 suggested second target
 */
public record AfterNewsSetup(
    String event,
    Instant releasedAt,
    AfterNewsKind kind,
    Direction direction,
    BigDecimal spikeHigh,
    BigDecimal spikeLow,
    boolean spikeUp,
    Instant at,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target1,
    BigDecimal target2) {

  /** Validates the fields. */
  public AfterNewsSetup {
    Objects.requireNonNull(event, "event");
    Objects.requireNonNull(releasedAt, "releasedAt");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(spikeHigh, "spikeHigh");
    Objects.requireNonNull(spikeLow, "spikeLow");
  }

  /** The spike's size in price points. */
  public BigDecimal spikeSize() {
    return spikeHigh.subtract(spikeLow);
  }

  /** One plain line for logs and the Autopilot card, for example "Move carried on up". */
  public String headline() {
    boolean up = direction == Direction.LONG;
    return switch (kind) {
      case FOLLOW_THROUGH -> up ? "Move carried on up" : "Move carried on down";
      case REVERSAL -> up ? "Drop fully reversed, buying" : "Jump fully reversed, selling";
    };
  }
}
