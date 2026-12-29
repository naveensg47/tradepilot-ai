package ai.tradepilot.api.autopilot;

import ai.tradepilot.risk.discipline.DailyReset;
import ai.tradepilot.risk.discipline.DisciplineProperties;
import ai.tradepilot.risk.discipline.DisciplineSettingsService;
import ai.tradepilot.risk.discipline.SettingsChangeResult;
import ai.tradepilot.risk.discipline.TradingMood;
import ai.tradepilot.risk.quality.SetupQualitySettings;
import ai.tradepilot.signal.SignalSettings;
import java.security.Principal;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Trading moods (ADR-0132): Calm, Balanced or Bold in one tap. The read shows what each would
 * change before anything does; the write goes through the same "tighten now, loosen tomorrow" rules
 * as Settings › Discipline. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/discipline/mood")
public class TradingMoodController {

  private static final Logger log = LoggerFactory.getLogger(TradingMoodController.class);

  private final DisciplineSettingsService service;
  private final DisciplineProperties properties;
  private final SignalSettings signals;
  private final SetupQualitySettings quality;
  private final Clock clock;

  /**
   * @param service settings rules
   * @param properties reset zone
   * @param signals the risk each signal asks for, which a trade never exceeds
   * @param quality the share of the risk weaker setups get
   * @param clock time source
   */
  public TradingMoodController(
      DisciplineSettingsService service,
      DisciplineProperties properties,
      SignalSettings signals,
      SetupQualitySettings quality,
      Clock clock) {
    this.service = service;
    this.properties = properties;
    this.signals = signals;
    this.quality = quality;
    this.clock = clock;
  }

  /**
   * The mood the account is in and what each mood would change. Changes nothing.
   *
   * @param principal signed-in user
   * @return the moods with their previews
   */
  @GetMapping
  public TradingMoodsView get(Principal principal) {
    return view(service.view(Accounts.of(principal)));
  }

  /**
   * Picks a mood: sets its limits, and leaves every other limit alone.
   *
   * @param principal signed-in user
   * @param body {@code {"mood": "CALM"}}
   * @return the moods after the change
   * @throws ResponseStatusException 400 when the mood is missing or unknown
   */
  @PutMapping
  public TradingMoodsView pick(Principal principal, @RequestBody MoodRequest body) {
    TradingMood mood = parse(body);
    UUID user = Accounts.of(principal);
    SettingsChangeResult result = service.update(user, mood.limits());
    log.info(
        "User {} picked the {} trading mood: {} limit(s) stricter now, {} waiting for the reset",
        user,
        mood,
        result.tightened().size(),
        result.pending().size());
    return view(result);
  }

  /** Reads the mood from the body. */
  private static TradingMood parse(MoodRequest body) {
    try {
      return TradingMood.valueOf(body.mood());
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "mood must be CALM, BALANCED or BOLD");
    }
  }

  /** Builds the view. */
  private TradingMoodsView view(SettingsChangeResult r) {
    return TradingMoodsView.from(
        r, signals.riskPct(), quality, DailyReset.next(clock.instant(), properties.resetZone()));
  }

  /**
   * Body of a pick.
   *
   * @param mood CALM, BALANCED or BOLD
   */
  public record MoodRequest(String mood) {}
}
