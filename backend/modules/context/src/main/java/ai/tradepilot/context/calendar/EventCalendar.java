package ai.tradepilot.context.calendar;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Port for scheduled market-moving events (hexagonal architecture). Phase 2 stores events typed in
 * by the user; Phase 3 adds an automatic feed behind the same interface, so the discipline layer
 * and the checklist score never change.
 */
public interface EventCalendar {

  /**
   * Lists events whose time lies in {@code [from, to]}, oldest first.
   *
   * @param from inclusive start
   * @param to inclusive end
   * @return events in the window
   */
  List<EconomicEvent> between(Instant from, Instant to);

  /**
   * Lists the high-impact events whose time lies in {@code [from, to]}, oldest first.
   *
   * @param from inclusive start
   * @param to inclusive end
   * @return high-impact events in the window
   */
  default List<EconomicEvent> highImpactBetween(Instant from, Instant to) {
    return between(from, to).stream().filter(EconomicEvent::isHighImpact).toList();
  }

  /**
   * Stores a new event.
   *
   * @param event event without id
   * @return the stored event with its id
   */
  EconomicEvent add(EconomicEvent event);

  /**
   * Looks up one event.
   *
   * @param id event id
   * @return the event, or empty
   */
  Optional<EconomicEvent> find(long id);

  /**
   * Deletes one event. Callers decide whether deleting is allowed (a blackout already running must
   * not be lifted in the moment).
   *
   * @param id event id
   * @return {@code true} if a row was deleted
   */
  boolean delete(long id);
}
