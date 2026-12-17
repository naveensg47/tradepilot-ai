package ai.tradepilot.analysis.gameplan;

import ai.tradepilot.analysis.judge.AiCallInfo;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * What the AI wrote for the day (ADR-0080).
 *
 * @param markets one plan per market, in the order asked
 * @param watch one or two plain sentences on what matters most today, {@code null} when unavailable
 * @param call the AI call's model and tokens, {@code null} when no call was made
 * @param unavailable why nothing was written ({@code null} when the plan is there)
 */
public record GamePlanNotes(
    List<MarketPlan> markets, String watch, AiCallInfo call, String unavailable) {

  /** Copies the list. */
  public GamePlanNotes {
    markets = markets == null ? List.of() : List.copyOf(markets);
  }

  /**
   * A plan that could not be written.
   *
   * @param reason why, in words for the log and the page
   * @param call the failed call, or {@code null}
   * @return the notes
   */
  public static GamePlanNotes unavailable(String reason, AiCallInfo call) {
    return new GamePlanNotes(List.of(), null, call, reason);
  }

  /** Returns {@code true} when the AI wrote the plan. */
  public boolean written() {
    return unavailable == null;
  }

  /** Which way the AI leans on a market today. */
  public enum Lean {
    /** Looking for buys. */
    UP,
    /** Looking for sells. */
    DOWN,
    /** No side yet: wait for the market to show its hand. */
    WAIT
  }

  /**
   * One market's plan.
   *
   * @param symbol instrument
   * @param lean which way the AI leans
   * @param why one plain sentence on why
   * @param levels the key prices to watch, nearest first
   * @param ifUp what the autopilot looks for if price goes up into the levels above
   * @param ifDown what the autopilot looks for if price goes down into the levels below
   */
  public record MarketPlan(
      String symbol, Lean lean, String why, List<Level> levels, String ifUp, String ifDown) {

    /** Requires the symbol and lean and copies the levels. */
    public MarketPlan {
      Objects.requireNonNull(symbol, "symbol");
      Objects.requireNonNull(lean, "lean");
      levels = levels == null ? List.of() : List.copyOf(levels);
    }
  }

  /**
   * One key price.
   *
   * @param price the price
   * @param label what it is, for example "yesterday's high"
   */
  public record Level(BigDecimal price, String label) {

    /** Requires both fields. */
    public Level {
      Objects.requireNonNull(price, "price");
      Objects.requireNonNull(label, "label");
    }
  }
}
