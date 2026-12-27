package ai.tradepilot.context.alerts;

import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.calendar.FeedEvent;
import ai.tradepilot.context.calendar.feed.CalendarFeedSettings;
import ai.tradepilot.context.impact.ImpactLevel;
import ai.tradepilot.context.impact.NewsImpactService;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Puts this week's Forex Factory releases into the event calendar (ADR-0167), so the pause around
 * big news works without a key. The past decides what is big: news that never moved bitcoin or gold
 * much is listed but pauses nothing, whatever colour Forex Factory gives it.
 *
 * <p>Off while a financecalendar.com key is set: that feed fills the same calendar, and both at
 * once would list every release twice.
 */
@Component
public class WeekCalendarStore {

  private static final Logger log = LoggerFactory.getLogger(WeekCalendarStore.class);
  private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
  private static final String HIGH = "High";

  private final EventCalendar calendar;
  private final NewsImpactService impact;
  private final CalendarFeedSettings keyFeed;

  /**
   * @param calendar where events are stored
   * @param impact what each kind of news did in the past
   * @param keyFeed the other automatic calendar, which goes first when it has a key
   */
  public WeekCalendarStore(
      EventCalendar calendar, NewsImpactService impact, CalendarFeedSettings keyFeed) {
    this.calendar = calendar;
    this.impact = impact;
    this.keyFeed = keyFeed;
  }

  /**
   * Stores the week. A database problem is logged, never passed on: the alerts for the AI, read
   * from the same file, must go on.
   *
   * @param week every release of the chosen countries, of any impact
   * @param now time of this sync
   */
  void save(List<WeekEvent> week, Instant now) {
    if (keyFeed.enabled()) {
      return;
    }
    List<FeedEvent> events = week.stream().map(this::toFeedEvent).filter(Objects::nonNull).toList();
    if (events.isEmpty()) {
      return;
    }
    try {
      int written = calendar.syncFeed(events, now.plus(keyFeed.lockBefore()), now);
      log.debug("News calendar: {} of {} releases stored or updated", written, events.size());
    } catch (RuntimeException e) {
      log.warn("News calendar not updated, stored events stay: {}", e.getMessage());
    }
  }

  /** Converts one release, or returns {@code null} when the calendar has no use for it. */
  private FeedEvent toFeedEvent(WeekEvent e) {
    ZonedDateTime local = e.time().atZone(NEW_YORK);
    // Midnight stands for "all day" or "time not known yet": there is no minute to pause around.
    if (e.title().isBlank() || local.toLocalTime().equals(LocalTime.MIDNIGHT)) {
      return null;
    }
    Optional<EventImpact> level = impactOf(e);
    if (level.isEmpty()) {
      return null;
    }
    String title = e.country().equals("USD") ? "US " + e.title() : e.country() + " " + e.title();
    // The file has no ids. A new time on the same day updates the row.
    String id = "ff:%s:%s:%s".formatted(e.country(), e.title(), local.toLocalDate());
    return new FeedEvent(id, title, e.time(), level.get());
  }

  /**
   * How much weight a release gets. Measured news goes by its past: only the biggest pauses
   * trading. News that was never measured, such as a speech by the Fed chair, pauses when Forex
   * Factory marks it high, and is left out otherwise.
   */
  private Optional<EventImpact> impactOf(WeekEvent e) {
    if (e.country().equals("USD")) {
      Optional<EventImpact> measured =
          impact
              .of(e.title())
              .map(k -> k.level() == ImpactLevel.BIG ? EventImpact.HIGH : EventImpact.MEDIUM);
      if (measured.isPresent()) {
        return measured;
      }
    }
    return e.impact().equals(HIGH) ? Optional.of(EventImpact.HIGH) : Optional.empty();
  }
}
