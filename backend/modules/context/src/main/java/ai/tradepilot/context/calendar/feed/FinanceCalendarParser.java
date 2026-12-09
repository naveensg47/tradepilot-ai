package ai.tradepilot.context.calendar.feed;

import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.calendar.FeedEvent;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads financecalendar.com's weekly answer: {@code {"events":[{"id":"…","title":"CPI
 * m/m","country":"US","impact":"high","release_at_utc":"2026-10-19T12:30:00+00:00","all_day":false}]}}.
 * All-day entries (holidays) have no release minute, so they are skipped: a blackout needs a time.
 */
@Component
class FinanceCalendarParser {

  private static final Logger log = LoggerFactory.getLogger(FinanceCalendarParser.class);

  private final JsonMapper json;

  /**
   * @param json JSON reader
   */
  FinanceCalendarParser(JsonMapper json) {
    this.json = json;
  }

  /**
   * Parses one answer.
   *
   * @param body response body
   * @return events with a usable id, title, time and impact
   * @throws IllegalArgumentException when the answer has no event list
   */
  List<FeedEvent> parse(byte[] body) {
    JsonNode events = json.readTree(body).path("events");
    if (!events.isArray()) {
      throw new IllegalArgumentException("no events list in the answer");
    }
    List<FeedEvent> result = new ArrayList<>();
    for (JsonNode node : events) {
      FeedEvent event = toEvent(node);
      if (event != null) {
        result.add(event);
      }
    }
    return result;
  }

  /** Converts one entry, or returns {@code null} when it cannot be used. */
  private static FeedEvent toEvent(JsonNode node) {
    String id = node.path("id").asString("");
    String title = node.path("title").asString("").strip();
    String time = node.path("release_at_utc").asString("");
    if (id.isEmpty() || title.isEmpty() || time.isEmpty() || node.path("all_day").asBoolean()) {
      return null;
    }
    EventImpact impact = impact(node.path("impact").asString(""));
    if (impact == null) {
      return null;
    }
    try {
      Instant at = OffsetDateTime.parse(time).toInstant();
      return new FeedEvent(id, withCountry(node.path("country").asString(""), title), at, impact);
    } catch (DateTimeParseException e) {
      log.debug("Calendar feed entry {} skipped, unreadable time {}", id, time);
      return null;
    }
  }

  /** Maps the feed's impact word. */
  private static EventImpact impact(String value) {
    return switch (value.toLowerCase(Locale.ROOT)) {
      case "high" -> EventImpact.HIGH;
      case "medium" -> EventImpact.MEDIUM;
      case "low" -> EventImpact.LOW;
      default -> null;
    };
  }

  /** Puts the country in front ("US CPI m/m") unless the title already starts with it. */
  private static String withCountry(String country, String title) {
    String code = country.strip().toUpperCase(Locale.ROOT);
    if (code.isEmpty() || title.toUpperCase(Locale.ROOT).startsWith(code + " ")) {
      return title;
    }
    return code + " " + title;
  }
}
