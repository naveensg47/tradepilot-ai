package ai.tradepilot.journal.owntrades;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Days and hours as the trader lives them: midnight to midnight in India (as in ADR-0117). */
final class IndianTime {

  private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

  private IndianTime() {}

  /** The moment on an Indian clock. */
  static ZonedDateTime at(Instant instant) {
    return instant.atZone(INDIA);
  }

  /** The Indian calendar day. */
  static LocalDate day(Instant instant) {
    return at(instant).toLocalDate();
  }
}
