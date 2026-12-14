package ai.tradepilot.api.autopilot;

import ai.tradepilot.risk.sleep.SleepMode;
import ai.tradepilot.risk.sleep.SleepProperties;
import ai.tradepilot.risk.sleep.SleepStatus;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Settings › Sleep mode (ADR-0052): the daily schedule, "I'm away until", and whether the safer
 * limits apply now. Requires a signed-in user. Starting or lengthening sleep mode takes effect at
 * once; a change that would end the current sleep earlier only applies to the next one.
 */
@RestController
@RequestMapping("/api/v1/sleep-mode")
public class SleepModeController {

  /** What changes while asleep, in plain words, shown on the Settings page. */
  static final List<String> WHILE_ASLEEP =
      List.of(
          "Risk per trade is halved.",
          "At most one trade open at a time.",
          "Only stronger signals: the minimum score is 15 points higher.",
          "After losses in a row, the break is an hour longer.",
          "Only unusual alerts reach your phone; the rest come as one message when you wake.");

  private final SleepMode sleep;
  private final SleepProperties properties;

  /**
   * @param sleep the sleep mode service
   * @param properties the schedule's time zone
   */
  public SleepModeController(SleepMode sleep, SleepProperties properties) {
    this.sleep = sleep;
    this.properties = properties;
  }

  /**
   * The set-up and whether sleep mode is on now.
   *
   * @param principal signed-in user
   * @return the view
   */
  @GetMapping
  public SleepModeView get(Principal principal) {
    return view(sleep.status(Accounts.of(principal)));
  }

  /**
   * Sets the daily schedule.
   *
   * @param principal signed-in user
   * @param body {@code {"enabled": true, "start": "23:30", "end": "07:00"}}
   * @return the view after the change
   * @throws ResponseStatusException 400 when a field is missing or start equals end
   */
  @PutMapping("/schedule")
  public SleepModeView schedule(Principal principal, @RequestBody ScheduleRequest body) {
    if (body == null || body.enabled() == null || body.start() == null || body.end() == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "enabled, start and end are required");
    }
    if (body.start().equals(body.end())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Start and end must be different times.");
    }
    UUID user = Accounts.of(principal);
    return view(sleep.setSchedule(user, body.enabled(), body.start(), body.end()));
  }

  /**
   * "I'm away until": sleep mode from now until then; {@code null} clears it for next time.
   *
   * @param principal signed-in user
   * @param body {@code {"until": "2026-12-15T01:30:00Z"}} or {@code {"until": null}}
   * @return the view after the change
   * @throws ResponseStatusException 400 when the time is in the past or more than 7 days away
   */
  @PutMapping("/away")
  public SleepModeView away(Principal principal, @RequestBody AwayRequest body) {
    try {
      return view(sleep.awayUntil(Accounts.of(principal), body == null ? null : body.until()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /** Builds the view. */
  private SleepModeView view(SleepStatus s) {
    return new SleepModeView(
        s.asleep(),
        s.until(),
        s.settings().scheduleEnabled(),
        s.settings().start(),
        s.settings().end(),
        properties.zone().getId(),
        s.settings().awayUntil(),
        s.nextStart(),
        WHILE_ASLEEP);
  }

  /**
   * Body of a schedule change.
   *
   * @param enabled whether the schedule is on
   * @param start daily start, local time, for example 23:30
   * @param end daily end, local time, for example 07:00
   */
  public record ScheduleRequest(Boolean enabled, LocalTime start, LocalTime end) {}

  /**
   * Body of "I'm away until".
   *
   * @param until when the trader is back; null clears it
   */
  public record AwayRequest(Instant until) {}

  /**
   * Sleep mode as Settings shows it.
   *
   * @param asleep whether the safer limits apply now
   * @param until when the current sleep ends (fixed; cannot be made earlier); null when awake
   * @param scheduleEnabled whether the daily schedule is on
   * @param start daily start, local time
   * @param end daily end, local time
   * @param zone the schedule's time zone
   * @param awayUntil a one-off "away until", or null
   * @param nextStart the next scheduled start, or null when the schedule is off
   * @param whileAsleep what changes while asleep, in plain words
   */
  public record SleepModeView(
      boolean asleep,
      Instant until,
      boolean scheduleEnabled,
      LocalTime start,
      LocalTime end,
      String zone,
      Instant awayUntil,
      Instant nextStart,
      List<String> whileAsleep) {}
}
