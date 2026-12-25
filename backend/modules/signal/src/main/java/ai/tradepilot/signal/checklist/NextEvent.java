package ai.tradepilot.signal.checklist;

import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Looks up the next high-impact event for the checklist's "event clear" item (ADR-0020). */
public final class NextEvent {

  private static final Logger log = LoggerFactory.getLogger(NextEvent.class);

  /** Not instantiable. */
  private NextEvent() {}

  /**
   * Title of the first high-impact event soon, or {@code null}. A calendar failure counts as "no
   * event known" and is logged, because the discipline layer re-checks the blackout before any
   * entry.
   *
   * @param calendar the event calendar
   * @param now from when
   * @param ahead how far to look
   * @return the title, or {@code null} for none
   */
  public static String title(EventCalendar calendar, Instant now, Duration ahead) {
    try {
      return calendar.highImpactBetween(now, now.plus(ahead)).stream()
          .findFirst()
          .map(EconomicEvent::title)
          .orElse(null);
    } catch (RuntimeException e) {
      log.warn("Event calendar unavailable for the checklist: {}", e.getMessage());
      return null;
    }
  }
}
