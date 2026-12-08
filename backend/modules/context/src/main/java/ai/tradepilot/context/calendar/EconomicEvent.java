package ai.tradepilot.context.calendar;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One scheduled market-moving event, such as a central bank rate decision.
 *
 * <p><b>Table {@code economic_event}</b> (Flyway V7). Why it exists: big scheduled news moves
 * prices violently and blows through stops. Events stored here let the discipline layer block new
 * entries around them (event blackout) and let the checklist score warn when one is close. Entered
 * by hand in Phase 2; filled by a calendar feed from Phase 3.
 *
 * @param id database id, {@code null} before it is saved
 * @param title short name, for example "US CPI"
 * @param eventTime when the event is released
 * @param impact expected impact; only {@code HIGH} starts a blackout
 * @param source {@code MANUAL} or {@code FEED}
 * @param createdBy user who entered it, {@code null} for feed events
 * @param createdAt when it was stored
 */
public record EconomicEvent(
    Long id,
    String title,
    Instant eventTime,
    EventImpact impact,
    String source,
    UUID createdBy,
    Instant createdAt) {

  /** Longest title accepted, matching the database check. */
  public static final int MAX_TITLE_LENGTH = 120;

  /** Validates the required fields and the title length. */
  public EconomicEvent {
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(eventTime, "eventTime");
    Objects.requireNonNull(impact, "impact");
    Objects.requireNonNull(source, "source");
    title = title.strip();
    if (title.isEmpty() || title.length() > MAX_TITLE_LENGTH) {
      throw new IllegalArgumentException(
          "title must be 1-%d characters".formatted(MAX_TITLE_LENGTH));
    }
  }

  /** Returns {@code true} if this event starts a blackout. */
  public boolean isHighImpact() {
    return impact == EventImpact.HIGH;
  }
}
