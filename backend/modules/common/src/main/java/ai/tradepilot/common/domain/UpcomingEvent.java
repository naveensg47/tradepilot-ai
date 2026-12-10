package ai.tradepilot.common.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A high-impact scheduled event coming up soon (ADR-0028), told to the AI so it can weigh the risk
 * of a sharp move. The discipline layer's blackout still applies separately.
 *
 * @param title short name, for example "US CPI m/m"
 * @param eventTime release time
 */
public record UpcomingEvent(String title, Instant eventTime) {

  /** Requires both fields. */
  public UpcomingEvent {
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(eventTime, "eventTime");
  }
}
