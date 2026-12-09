package ai.tradepilot.api.signals;

import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.targetcheck.TargetCheck;
import ai.tradepilot.signal.timeframe.SignalTimeframeService;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Signal settings and the target check (ADR-0025): which candle size each instrument's signals use,
 * and how often past setups reached the trader's own point target before the stop.
 */
@RestController
@RequestMapping("/api/v1/signals")
public class SignalSettingsController {

  private final SignalTimeframeService timeframes;
  private final TargetCheck targetCheck;
  private final DailyAiBudget ai;

  /**
   * @param timeframes each instrument's signal candle size
   * @param targetCheck the target check
   * @param ai today's AI spending against the daily cap
   */
  public SignalSettingsController(
      SignalTimeframeService timeframes, TargetCheck targetCheck, DailyAiBudget ai) {
    this.timeframes = timeframes;
    this.targetCheck = targetCheck;
    this.ai = ai;
  }

  /**
   * Every instrument's signal candle size.
   *
   * @return the choices, the AI calls they need and today's AI spending
   */
  @GetMapping("/timeframes")
  public TimeframesView timeframes() {
    return view();
  }

  /**
   * Chooses one instrument's signal candle size; applies from the next close of that size.
   *
   * @param principal the signed-in user
   * @param symbol instrument symbol
   * @param body the candle size code: {@code 15m}, {@code 1h} or {@code 4h}
   * @return every instrument's choice after the change
   * @throws ResponseStatusException 400 for an unknown instrument or size
   */
  @PutMapping("/timeframes/{symbol}")
  public TimeframesView choose(
      Principal principal, @PathVariable String symbol, @RequestBody TimeframeRequest body) {
    UUID user = userOf(principal);
    try {
      Timeframe timeframe = Timeframe.fromCode(String.valueOf(body.timeframe()));
      timeframes.choose(symbol.toUpperCase(Locale.ROOT), timeframe, user);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    return view();
  }

  /**
   * Runs the target check for one instrument.
   *
   * @param symbol instrument symbol
   * @param points target in price points; defaults to the configured target for the instrument
   * @return the report
   * @throws ResponseStatusException 400 for an unknown instrument or a missing or bad target
   */
  @GetMapping("/target-check")
  public TargetCheckView targetCheck(
      @RequestParam String symbol, @RequestParam(required = false) BigDecimal points) {
    String normalised = symbol.toUpperCase(Locale.ROOT);
    BigDecimal target = points != null ? points : targetCheck.defaultPoints(normalised);
    if (target == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Give points: no default target for " + normalised);
    }
    try {
      return TargetCheckView.from(targetCheck.run(normalised, target));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /** Builds the timeframes view. */
  private TimeframesView view() {
    return TimeframesView.of(SignalTimeframeService.CHOICES, timeframes.all(), ai.status());
  }

  /** Returns the signed-in user's id, or 401. */
  private static UUID userOf(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }

  /**
   * Body of the choose request.
   *
   * @param timeframe candle size code
   */
  public record TimeframeRequest(String timeframe) {}
}
