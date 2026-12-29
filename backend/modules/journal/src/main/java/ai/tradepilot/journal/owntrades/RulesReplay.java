package ai.tradepilot.journal.owntrades;

import java.math.BigDecimal;
import java.util.List;

/**
 * The trader's own trades as they were, and as they would have been with the app's limits kept
 * (ADR-0161): the same entries and exits, with other sizes and fewer trades. It is not what the
 * autopilot would have done, because the autopilot picks its own entries.
 *
 * @param limits the trader's settings that were used
 * @param moneyIn balance at the first trade plus later deposits; the same in both cases
 * @param actual what happened
 * @param withRules the result with every rule kept
 * @param steps the rules switched on one after the other; each result includes the rules before it
 * @param ownStop trades sized by their own stop; the others by the usual stop of their market
 */
public record RulesReplay(
    Limits limits,
    BigDecimal moneyIn,
    Outcome actual,
    Outcome withRules,
    List<Step> steps,
    int ownStop) {

  /** The rules, in the order they are switched on. */
  public enum Rule {
    /** Risk per trade and largest position. */
    SIZE,
    /** Trades per day. */
    TRADES_PER_DAY,
    /** Stop for the day at the loss limit. */
    DAILY_LOSS,
    /** Break after losses in a row. */
    LOSS_BREAK,
    /** Open trades at once. */
    OPEN_TRADES,
    /** Half size in Recovery mode; half size or a stop after a good day. */
    PROTECTION
  }

  /**
   * The settings used.
   *
   * @param riskPct risk per trade in percent of the balance
   * @param maxLeverage largest position as a multiple of the balance
   * @param maxTradesPerDay trades per day
   * @param dailyLossPct daily loss limit in percent of the balance
   * @param lossStreak losses in a row before a break
   * @param cooldownMinutes length of the break
   * @param maxOpenPositions open trades at once
   */
  public record Limits(
      BigDecimal riskPct,
      BigDecimal maxLeverage,
      int maxTradesPerDay,
      BigDecimal dailyLossPct,
      int lossStreak,
      int cooldownMinutes,
      int maxOpenPositions) {}

  /**
   * One result.
   *
   * @param trades trades taken
   * @param wins trades that made money after costs
   * @param fees fees paid
   * @param net result after all costs
   * @param worstTrade largest single loss (negative), or zero without a loss
   */
  public record Outcome(
      int trades, int wins, BigDecimal fees, BigDecimal net, BigDecimal worstTrade) {}

  /**
   * The result after switching on one more rule.
   *
   * @param rule the rule added
   * @param trades trades still taken
   * @param net result after all costs
   */
  public record Step(Rule rule, int trades, BigDecimal net) {}
}
