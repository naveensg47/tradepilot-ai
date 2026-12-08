package ai.tradepilot.api.autopilot;

import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Manual event calendar (Phase 2b): the user enters big scheduled news so the autopilot pauses
 * around it. Adding an event tightens and applies at once; deleting a high-impact event whose pause
 * has already started would lift a running blackout, so it is refused until the pause is over.
 */
@RestController
@RequestMapping("/api/v1/calendar/events")
public class CalendarController {

  private static final int MAX_DAYS = 60;

  private final EventCalendar calendar;
  private final DisciplineEngine engine;
  private final Clock clock;

  /**
   * @param calendar event store
   * @param engine the account's blackout window
   * @param clock time source
   */
  public CalendarController(EventCalendar calendar, DisciplineEngine engine, Clock clock) {
    this.calendar = calendar;
    this.engine = engine;
    this.clock = clock;
  }

  /**
   * Events from one day ago to {@code days} ahead.
   *
   * @param days how far ahead, 1 to 60
   * @return events, oldest first
   */
  @GetMapping
  public List<EconomicEvent> list(@RequestParam(defaultValue = "14") int days) {
    if (days < 1 || days > MAX_DAYS) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "days must be between 1 and " + MAX_DAYS);
    }
    Instant now = clock.instant();
    return calendar.between(now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(days)));
  }

  /**
   * Adds an event.
   *
   * @param principal signed-in user
   * @param body title, time and impact
   * @return the stored event
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public EconomicEvent add(Principal principal, @RequestBody NewEvent body) {
    if (body == null || body.eventTime() == null || body.impact() == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "title, eventTime and impact are required");
    }
    try {
      EventImpact impact = EventImpact.valueOf(body.impact().toUpperCase(Locale.ROOT));
      return calendar.add(
          new EconomicEvent(
              null,
              body.title() == null ? "" : body.title(),
              body.eventTime(),
              impact,
              "MANUAL",
              Accounts.of(principal),
              clock.instant()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Deletes an event, unless it is high impact and its pause has started and not ended.
   *
   * @param principal signed-in user
   * @param id event id
   * @throws ResponseStatusException 404 when missing, 409 while its pause is running
   */
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(Principal principal, @PathVariable long id) {
    EconomicEvent event =
        calendar
            .find(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No event " + id));
    if (event.isHighImpact()) {
      DisciplineSettings s = engine.profile(Accounts.of(principal)).settings();
      Instant now = clock.instant();
      Instant pauseStart = event.eventTime().minus(Duration.ofMinutes(s.blackoutBeforeMinutes()));
      Instant pauseEnd = event.eventTime().plus(Duration.ofMinutes(s.blackoutAfterMinutes()));
      if (!now.isBefore(pauseStart) && now.isBefore(pauseEnd)) {
        throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "The news pause for this event is running; it can be removed after " + pauseEnd);
      }
    }
    calendar.delete(id);
  }

  /**
   * Body of a new event.
   *
   * @param title short name, for example "US CPI"
   * @param eventTime when it is released (ISO-8601 with offset)
   * @param impact HIGH, MEDIUM or LOW
   */
  public record NewEvent(String title, Instant eventTime, String impact) {}
}
