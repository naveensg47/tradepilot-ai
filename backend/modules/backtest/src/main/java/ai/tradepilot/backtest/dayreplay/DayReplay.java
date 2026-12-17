package ai.tradepilot.backtest.dayreplay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * One instrument's day, ready to play back on the chart (ADR-0066).
 *
 * @param symbol instrument
 * @param date the day, in the trader's time zone
 * @param zone that time zone
 * @param from start of the day
 * @param to end of the day, or now for today
 * @param candleSize {@code 1m} for real-market history, {@code 5m} when only stored candles were
 *     available
 * @param candles the day's candles, oldest first
 * @param plans the AI's plans that were armed at any moment of the day
 * @param trades the account's trades that were live at any moment of the day
 * @param events every moment of the day in time order
 * @param note a plain-language note about the data (for example a fallback), or {@code null}
 */
public record DayReplay(
    String symbol,
    LocalDate date,
    String zone,
    Instant from,
    Instant to,
    String candleSize,
    List<Bar> candles,
    List<PlanView> plans,
    List<DayTrade> trades,
    List<DayEvent> events,
    String note) {

  /**
   * One candle, time in epoch seconds as the chart library expects.
   *
   * @param time open time, epoch seconds
   * @param open open
   * @param high high
   * @param low low
   * @param close close
   */
  public record Bar(long time, double open, double high, double low, double close) {}

  /**
   * A plan with what it would have done if left to run to its expiry (the trade-map replay's
   * TO_EXPIRY window, after costs).
   *
   * @param plan the plan
   * @param whatIf the replay's outcome, for example {@code WIN}, {@code LOSS} or {@code
   *     NOT_TRIGGERED}; {@code null} when not replayed
   * @param whatIfR the plan rule's result in R after costs, or {@code null}
   */
  public record PlanView(DayPlan plan, String whatIf, Double whatIfR, ShadowRetest shadow) {
    /** As-of snapshots and older callers omit hypothetical evidence. */
    public PlanView(DayPlan plan, String whatIf, Double whatIfR) {
      this(plan, whatIf, whatIfR, null);
    }
  }
}
