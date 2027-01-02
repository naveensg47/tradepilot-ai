package ai.tradepilot.execution.manager;

import java.time.Duration;

/**
 * Which exit rules the manager follows for a trade (ADR-0026, ADR-0031).
 *
 * <p>A trade made by the trading style's own rules gets the standard plan. A trade made by a
 * strategy adopted from the strategy lab exits the way the strategy was tested: its stop and target
 * stay on the exchange, the stop may move to the entry once, and the trade is closed at the
 * strategy's time limit. No partial exit, no trailing stop and no early exit, because the test had
 * none of them.
 */
public enum ExitPlan {
  /** Partial exit at target 1, stop to break-even, trailing stop, time stop before target 1. */
  STANDARD,
  /** Stop and target stay as placed; closed at the strategy's time limit. */
  FIXED,
  /** As {@link #FIXED}, and the stop moves to the entry once target 1 (the trigger) is reached. */
  FIXED_BREAK_EVEN,
  /**
   * As {@link #FIXED}, without a time limit, and held over the weekend: a multi-day breakout was
   * tested that way and its stop is far away (ADR-0130).
   */
  MULTI_DAY,
  /**
   * As {@link #FIXED}, and always closed after {@link #RANGE_TRIAL_LIMIT}, also while time stops
   * are off (ADR-0116): the sideways trial was tested that way, and it must not hold a market that
   * another strategy may want (ADR-0146).
   */
  RANGE_TRIAL,
  /** As {@link #RANGE_TRIAL}, closed after {@link #NEWS_LIMIT}: a news trade (ADR-0168). */
  NEWS_FIRST_MOVE,
  /** As {@link #RANGE_TRIAL}, closed after {@link #NIGHT_LIMIT}: gold's night return (ADR-0209). */
  GOLD_NIGHT_RETURN;

  /** Longest a sideways trial trade runs. */
  static final Duration RANGE_TRIAL_LIMIT = Duration.ofHours(24);

  /** Longest a news trade runs. */
  static final Duration NEWS_LIMIT = Duration.ofHours(2);

  /** Longest a gold night return runs: from 17:55 to 18:30 New York time. */
  static final Duration NIGHT_LIMIT = Duration.ofMinutes(35);

  /**
   * How long a trade may run at most, also while time stops are off (ADR-0116).
   *
   * @return the limit, or {@code null} when the plan has none of its own
   */
  Duration ownLimit() {
    return switch (this) {
      case RANGE_TRIAL -> RANGE_TRIAL_LIMIT;
      case NEWS_FIRST_MOVE -> NEWS_LIMIT;
      case GOLD_NIGHT_RETURN -> NIGHT_LIMIT;
      default -> null;
    };
  }

  /** Returns {@code true} when the stop and target stay as placed, apart from break-even. */
  public boolean fixed() {
    return this != STANDARD;
  }
}
