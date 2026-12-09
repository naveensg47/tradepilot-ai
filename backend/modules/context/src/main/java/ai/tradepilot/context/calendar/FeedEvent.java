package ai.tradepilot.context.calendar;

import java.time.Instant;
import java.util.Objects;

/**
 * One event as an automatic calendar feed reports it, before it is stored (ADR-0028).
 *
 * @param externalId the feed's own id, so a later sync updates the same row
 * @param title short name, already prefixed with the country
 * @param eventTime release time
 * @param impact expected impact
 */
public record FeedEvent(String externalId, String title, Instant eventTime, EventImpact impact) {

  /** Validates the required fields and trims the title to the stored length. */
  public FeedEvent {
    Objects.requireNonNull(externalId, "externalId");
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(eventTime, "eventTime");
    Objects.requireNonNull(impact, "impact");
    title = title.strip();
    if (title.isEmpty()) {
      throw new IllegalArgumentException("title must not be blank");
    }
    if (title.length() > EconomicEvent.MAX_TITLE_LENGTH) {
      title = title.substring(0, EconomicEvent.MAX_TITLE_LENGTH).strip();
    }
  }
}
