package ai.tradepilot.api.autopilot;

import ai.tradepilot.signal.pipeline.MarketHoursSettings.WeeklyClosure;
import ai.tradepilot.signal.pipeline.WeekendPause;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The weekend pause switch for the Settings page (ADR-0048): no new trades on any instrument from
 * Friday evening to Sunday evening New York time. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/weekend-pause")
public class WeekendPauseController {

  private final WeekendPause pause;

  /**
   * @param pause the switch
   */
  public WeekendPauseController(WeekendPause pause) {
    this.pause = pause;
  }

  /**
   * The switch and its window.
   *
   * @return on or off, with the window in words
   */
  @GetMapping
  public WeekendPauseView get() {
    return view(pause.isOn());
  }

  /**
   * Switches the pause on or off.
   *
   * @param body {@code {"enabled": true|false}}
   * @return the new state
   * @throws ResponseStatusException 400 without {@code enabled}
   */
  @PutMapping
  public WeekendPauseView set(@RequestBody SwitchRequest body) {
    if (body == null || body.enabled() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enabled must be true or false");
    }
    return view(pause.set(body.enabled()));
  }

  /** Builds the view. */
  private WeekendPauseView view(boolean enabled) {
    WeeklyClosure w = pause.window();
    return new WeekendPauseView(
        enabled,
        "%s %s to %s %s (%s)"
            .formatted(
                title(w.closeDay().name()),
                w.closeTime(),
                title(w.openDay().name()),
                w.openTime(),
                w.zone()));
  }

  /** "FRIDAY" -> "Friday". */
  private static String title(String day) {
    return day.charAt(0) + day.substring(1).toLowerCase(java.util.Locale.ROOT);
  }

  /**
   * Body of a switch.
   *
   * @param enabled on or off
   */
  public record SwitchRequest(Boolean enabled) {}

  /**
   * The switch as the Settings page shows it.
   *
   * @param enabled {@code true}: no new trades at the weekend
   * @param window when, in words, for example "Friday 17:00 to Sunday 18:00 (America/New_York)"
   */
  public record WeekendPauseView(boolean enabled, String window) {}
}
