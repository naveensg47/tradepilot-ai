package ai.tradepilot.api.insights;

import ai.tradepilot.analysis.gameplan.GamePlanNotes;
import ai.tradepilot.signal.gameplan.GamePlan;
import ai.tradepilot.signal.gameplan.GamePlanService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The morning game plan card on Home (ADR-0080): today's plan, and a way to ask for a new one at
 * most every 30 minutes (each costs one AI call). Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/game-plan")
public class GamePlanController {

  private final GamePlanService service;

  /**
   * @param service makes and keeps the plan
   */
  public GamePlanController(GamePlanService service) {
    this.service = service;
  }

  /**
   * Today's plan.
   *
   * @return the card's data; {@code plan} is {@code null} before the plan time
   */
  @GetMapping
  public GamePlanCard get() {
    return card(service.today().orElse(null));
  }

  /**
   * Makes a new plan now.
   *
   * @return the card with the new plan
   * @throws ResponseStatusException 429 when the last plan is too recent, 409 when the plan is off
   */
  @PostMapping("/refresh")
  public GamePlanCard refresh() {
    if (!service.settings().enabled()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "The game plan is switched off.");
    }
    GamePlan plan =
        service
            .refresh()
            .orElseThrow(() ->
                new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "A plan was made a few minutes ago; ask again later."));
    return card(plan);
  }

  /** Builds the card. */
  private GamePlanCard card(GamePlan plan) {
    return new GamePlanCard(
        service.settings().enabled(),
        service.settings().at(),
        service.settings().zone().getId(),
        service.nextRefreshAt().orElse(null),
        plan == null ? null : PlanView.from(plan));
  }

  /**
   * The card's data.
   *
   * @param enabled whether the plan is made each morning
   * @param planTime when it is made, in {@code planZone}
   * @param planZone the time zone of {@code planTime}
   * @param nextRefreshAt when a new plan may be asked for; {@code null} for now
   * @param plan today's plan, {@code null} before it is made
   */
  public record GamePlanCard(
      boolean enabled, LocalTime planTime, String planZone, Instant nextRefreshAt, PlanView plan) {}

  /**
   * Today's plan.
   *
   * @param day the plan's day
   * @param madeAt when it was made
   * @param written whether the AI wrote it
   * @param unavailable why the AI could not, else {@code null}
   * @param watch what matters most today
   * @param markets one plan per market
   * @param news today's high-impact news
   * @param opens market opens still to come
   * @param skipped markets left out and why
   */
  public record PlanView(
      LocalDate day,
      Instant madeAt,
      boolean written,
      String unavailable,
      String watch,
      List<MarketView> markets,
      List<MomentView> news,
      List<MomentView> opens,
      List<String> skipped) {

    /** Converts a plan. */
    static PlanView from(GamePlan p) {
      GamePlanNotes n = p.notes();
      return new PlanView(
          p.day(),
          p.madeAt(),
          n.written(),
          n.unavailable(),
          n.watch(),
          n.markets().stream().map(MarketView::from).toList(),
          p.news().stream().map(MomentView::from).toList(),
          p.opens().stream().map(MomentView::from).toList(),
          p.skipped());
    }
  }

  /**
   * One market's plan. Prices are decimal strings, like every price the API sends.
   *
   * @param symbol instrument
   * @param lean UP, DOWN or WAIT
   * @param why why, in plain words
   * @param levels key prices, nearest first
   * @param ifUp the plan if price rises
   * @param ifDown the plan if price falls
   */
  public record MarketView(
      String symbol, String lean, String why, List<LevelView> levels, String ifUp, String ifDown) {

    /** Converts a market plan. */
    static MarketView from(GamePlanNotes.MarketPlan m) {
      return new MarketView(
          m.symbol(),
          m.lean().name(),
          m.why(),
          m.levels().stream().map(LevelView::from).toList(),
          m.ifUp(),
          m.ifDown());
    }
  }

  /**
   * One key price.
   *
   * @param price the price as a decimal string
   * @param label what it is
   */
  public record LevelView(String price, String label) {

    /** Converts a level. */
    static LevelView from(GamePlanNotes.Level l) {
      BigDecimal p = l.price().stripTrailingZeros();
      return new LevelView(p.toPlainString(), l.label());
    }
  }

  /**
   * A named moment.
   *
   * @param name for example {@code US CPI}
   * @param at when
   */
  public record MomentView(String name, Instant at) {

    /** Converts a moment. */
    static MomentView from(GamePlan.Moment m) {
      return new MomentView(m.name(), m.at());
    }
  }
}
