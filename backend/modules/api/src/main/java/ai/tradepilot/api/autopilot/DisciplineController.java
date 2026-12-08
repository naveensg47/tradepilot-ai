package ai.tradepilot.api.autopilot;

import ai.tradepilot.risk.discipline.DailyReset;
import ai.tradepilot.risk.discipline.DisciplineProperties;
import ai.tradepilot.risk.discipline.DisciplineSetting;
import ai.tradepilot.risk.discipline.DisciplineSettingsService;
import ai.tradepilot.risk.discipline.SettingsChangeResult;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Settings › Discipline (ADR-0014): read the limits, and change them under "tighten now, loosen
 * tomorrow". A request that only tightens answers {@code 200}; one that loosens anything answers
 * {@code 202 Accepted}, because that part applies at the next reset.
 */
@RestController
@RequestMapping("/api/v1/discipline")
public class DisciplineController {

  private final DisciplineSettingsService service;
  private final DisciplineProperties properties;
  private final Clock clock;

  /**
   * @param service settings rules
   * @param properties reset zone
   * @param clock time source
   */
  public DisciplineController(
      DisciplineSettingsService service, DisciplineProperties properties, Clock clock) {
    this.service = service;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * The limits in force and any waiting changes.
   *
   * @param principal signed-in user
   * @return the settings
   */
  @GetMapping
  public DisciplineSettingsView get(Principal principal) {
    return DisciplineSettingsView.from(service.view(Accounts.of(principal)), nextReset());
  }

  /**
   * Requests new values. Keys left out are unchanged.
   *
   * @param principal signed-in user
   * @param body {@code {"values": {"dailyLossPct": 2, "maxTradesPerDay": 6}}}
   * @return 200 when everything applied now, 202 when any part waits for the reset
   * @throws ResponseStatusException 400 for an unknown key or a value out of range
   */
  @PutMapping
  public ResponseEntity<DisciplineSettingsView> put(
      Principal principal, @RequestBody UpdateRequest body) {
    if (body == null || body.values() == null || body.values().isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "values must not be empty");
    }
    Map<DisciplineSetting, BigDecimal> requested = new EnumMap<>(DisciplineSetting.class);
    SettingsChangeResult result;
    try {
      body.values().forEach((key, value) -> requested.put(DisciplineSetting.fromKey(key), value));
      result = service.update(Accounts.of(principal), requested);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    boolean waits =
        result.pending().stream()
            .anyMatch(p ->
                requested.containsKey(p.setting())
                    && requested.get(p.setting()).compareTo(p.newValue()) == 0);
    return ResponseEntity.status(waits ? HttpStatus.ACCEPTED : HttpStatus.OK)
        .body(DisciplineSettingsView.from(result, nextReset()));
  }

  /** Next daily reset. */
  private Instant nextReset() {
    return DailyReset.next(clock.instant(), properties.resetZone());
  }

  /**
   * Body of a settings change.
   *
   * @param values new values by key
   */
  public record UpdateRequest(Map<String, BigDecimal> values) {}
}
