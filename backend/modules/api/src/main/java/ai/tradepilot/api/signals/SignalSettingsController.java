package ai.tradepilot.api.signals;

import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.live.LiveAnalysis;
import ai.tradepilot.signal.live.LiveAnalysisService;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.targetcheck.TargetCheck;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Signal settings (ADR-0029): each instrument's trading style (Scalp, Intraday, Swing), "Analyse
 * now", and the target check (ADR-0025): how often past setups reached the trader's own point
 * target before the stop.
 */
@RestController
@RequestMapping("/api/v1/signals")
public class SignalSettingsController {

  private final TradingStyleService styles;
  private final TargetCheck targetCheck;
  private final DailyAiBudget ai;
  private final LiveAnalysisService live;
  private final TradeTypeSettings types;

  /**
   * @param styles each instrument's trading style
   * @param targetCheck the target check
   * @param ai today's AI spending against the daily cap
   * @param live "Analyse now"
   * @param types the trade types each market takes
   */
  public SignalSettingsController(
      TradingStyleService styles,
      TargetCheck targetCheck,
      DailyAiBudget ai,
      LiveAnalysisService live,
      TradeTypeSettings types) {
    this.styles = styles;
    this.targetCheck = targetCheck;
    this.ai = ai;
    this.live = live;
    this.types = types;
  }

  /**
   * The styles on offer and every instrument's style.
   *
   * @return the styles, the choices and today's AI spending
   */
  @GetMapping("/styles")
  public StylesView styles() {
    return view();
  }

  /**
   * Chooses one instrument's trading style; applies from the next close of its candle size.
   *
   * @param principal the signed-in user
   * @param symbol instrument symbol
   * @param body the style: {@code SCALP}, {@code INTRADAY} or {@code SWING}
   * @return every instrument's choice after the change
   * @throws ResponseStatusException 400 for an unknown instrument or style
   */
  @PutMapping("/styles/{symbol}")
  public StylesView choose(
      Principal principal, @PathVariable String symbol, @RequestBody StyleRequest body) {
    UUID user = userOf(principal);
    try {
      styles.choose(symbol.toUpperCase(Locale.ROOT), TradingStyle.parse(body.style()), user);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    return view();
  }

  /**
   * "Analyse now": the autopilot's code rules and AI on the newest candle of one instrument, as a
   * plan to draw on the chart. Never trades; an answer is reused for a minute.
   *
   * @param symbol instrument symbol
   * @return the analysis
   * @throws ResponseStatusException 400 for an unknown instrument, 409 when history is missing
   */
  @PostMapping("/analyse/{symbol}")
  public LiveAnalysis analyse(@PathVariable String symbol) {
    try {
      return live.analyse(symbol.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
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

  /** Builds the styles view. */
  private StylesView view() {
    return StylesView.of(styles.settings(), styles.all(), types, ai.status());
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
   * @param style style name
   */
  public record StyleRequest(String style) {}
}
