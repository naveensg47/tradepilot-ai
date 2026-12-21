package ai.tradepilot.common.exchange;

import java.time.Instant;
import java.util.Objects;

/**
 * Published after the app switched Delta accounts (ADR-0109), once the change is committed. The
 * price stream reconnects to the new account's socket on it.
 *
 * @param from the account used before
 * @param to the account used from now on
 * @param at when the switch was saved
 */
public record ExchangeVenueChangedEvent(ExchangeVenue from, ExchangeVenue to, Instant at) {

  /** Requires every field. */
  public ExchangeVenueChangedEvent {
    Objects.requireNonNull(from, "from");
    Objects.requireNonNull(to, "to");
    Objects.requireNonNull(at, "at");
  }
}
