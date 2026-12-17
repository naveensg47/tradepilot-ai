package ai.tradepilot.signal.gameplan;

import ai.tradepilot.analysis.gameplan.GamePlanNotes;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * The day's game plan (ADR-0080): the AI's notes next to the facts code knows for sure.
 *
 * @param day the plan's day, in the plan's time zone
 * @param madeAt when it was made
 * @param notes what the AI wrote, or why it could not
 * @param news today's high-impact news, soonest first
 * @param opens today's market opens still to come, soonest first
 * @param skipped markets left out and why, for example gold at the weekend
 */
public record GamePlan(
    LocalDate day,
    Instant madeAt,
    GamePlanNotes notes,
    List<Moment> news,
    List<Moment> opens,
    List<String> skipped) {

  /** Requires the day, time and notes; copies the lists. */
  public GamePlan {
    Objects.requireNonNull(day, "day");
    Objects.requireNonNull(madeAt, "madeAt");
    Objects.requireNonNull(notes, "notes");
    news = news == null ? List.of() : List.copyOf(news);
    opens = opens == null ? List.of() : List.copyOf(opens);
    skipped = skipped == null ? List.of() : List.copyOf(skipped);
  }

  /**
   * A named moment of the day.
   *
   * @param name for example {@code US CPI} or {@code London open}
   * @param at when it happens
   */
  public record Moment(String name, Instant at) {}
}
