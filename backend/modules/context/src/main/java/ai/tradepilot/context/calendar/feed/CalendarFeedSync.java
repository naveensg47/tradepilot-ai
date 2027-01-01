package ai.tradepilot.context.calendar.feed;

import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.FeedEvent;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Fills the event calendar from financecalendar.com (ADR-0028), so the event blackout and the
 * checklist score's "event clear" item work without typing events in. Manual entry keeps working
 * beside it.
 *
 * <p>Call budget: the free key allows 10 calls a day and 100 a month. Each sync costs one call per
 * country for this week, plus one for next week from Friday to Sunday (UTC), and a sync is skipped
 * while the last successful one is younger than {@code refresh-every} (checked in the database, so
 * restarts cost nothing). With the defaults (US, 12 hours) that is about 85 calls a month.
 */
@Service
public class CalendarFeedSync {

  private static final Logger log = LoggerFactory.getLogger(CalendarFeedSync.class);

  private final ContextHttp http;
  private final FinanceCalendarParser parser;
  private final EventCalendar calendar;
  private final CalendarFeedSettings settings;
  private final Clock clock;

  /**
   * @param http feed access
   * @param parser answer reader
   * @param calendar where events are stored
   * @param settings key, countries and timing
   * @param clock time source
   */
  CalendarFeedSync(
      ContextHttp http,
      FinanceCalendarParser parser,
      EventCalendar calendar,
      CalendarFeedSettings settings,
      Clock clock) {
    this.http = http;
    this.parser = parser;
    this.calendar = calendar;
    this.settings = settings;
    this.clock = clock;
  }

  /** Checks every hour whether a sync is due; the first check runs shortly after startup. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.context.calendar-feed.initial-delay:30s}",
      fixedDelayString = "${tradepilot.context.calendar-feed.check-every:1h}")
  public void syncIfDue() {
    if (!settings.enabled()) {
      log.debug("Calendar feed off: no FINANCECALENDAR_API_KEY");
      return;
    }
    Instant now = clock.instant();
    Optional<Instant> last = calendar.lastFeedSync();
    if (last.isPresent() && last.get().isAfter(now.minus(settings.refreshEvery()))) {
      log.debug("Calendar feed synced at {}, next after {}", last.get(), settings.refreshEvery());
      return;
    }
    sync(now);
  }

  /**
   * Fetches and stores the events now.
   *
   * @param now current time
   * @return rows written, or -1 when the feed could not be read
   */
  int sync(Instant now) {
    List<FeedEvent> events = new ArrayList<>();
    try {
      for (String country : settings.countries()) {
        events.addAll(parser.parse(http.get(url(country, false), headers())));
        if (needsNextWeek(now)) {
          events.addAll(parser.parse(http.get(url(country, true), headers())));
        }
      }
    } catch (FeedException | IllegalArgumentException e) {
      log.warn("Calendar feed unavailable, keeping stored events: {}", e.getMessage());
      return -1;
    }
    int written = calendar.syncFeed(events, now.plus(settings.lockBefore()), now);
    log.info("Calendar feed: {} events read, {} stored or updated", events.size(), written);
    return written;
  }

  /** From Friday on, next week's Monday events are close enough to matter. */
  private static boolean needsNextWeek(Instant now) {
    DayOfWeek day = now.atOffset(ZoneOffset.UTC).getDayOfWeek();
    return day == DayOfWeek.FRIDAY || day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
  }

  /** Builds the weekly URL for one country. */
  private String url(String country, boolean nextWeek) {
    String query =
        "impact="
            + encode(settings.impact())
            + "&country="
            + encode(country)
            + (nextWeek ? "&which=next" : "");
    return settings.url() + (settings.url().contains("?") ? "&" : "?") + query;
  }

  /** The key goes in a header, never in the URL, so it never appears in logs. */
  private Map<String, String> headers() {
    return Map.of("X-API-Key", settings.apiKey(), "Accept", "application/json");
  }

  /** URL-encodes one query value. */
  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
