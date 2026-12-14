package ai.tradepilot.risk.discipline;

import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.risk.sleep.SleepStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Where an account stands right now: its state, every reason that holds, and the meters behind
 * them. Shown on the Autopilot page and read by the pre-trade gate.
 *
 * @param state strongest state that applies
 * @param reasons every reason that blocks new trades, in plain words; empty when active
 * @param until when the current state is expected to end; {@code null} when open-ended (active, or
 *     paused until prices recover)
 * @param meters today's counters against their limits
 * @param feed latency watchdog snapshot
 * @param killedAt when the kill switch was pressed; {@code null} when not killed
 * @param resumeAt when trading resumes after a kill; {@code null} until a resume is requested
 * @param lastReset start of today's trading day
 * @param nextReset start of the next trading day
 * @param settings limits in force (the safer sleep-mode limits while asleep, ADR-0052)
 * @param sleep whether the trader is asleep or away, and until when
 */
public record DisciplineStatus(
    DisciplineState state,
    List<String> reasons,
    Instant until,
    Meters meters,
    FeedHealth feed,
    Instant killedAt,
    Instant resumeAt,
    Instant lastReset,
    Instant nextReset,
    DisciplineSettings settings,
    SleepStatus sleep) {

  /** Copies the reasons. */
  public DisciplineStatus {
    reasons = List.copyOf(reasons);
  }

  /** Returns {@code true} if new trades may open. */
  public boolean active() {
    return state == DisciplineState.ACTIVE;
  }

  /**
   * Today's counters.
   *
   * @param equityAtReset equity at today's reset
   * @param pnlToday profit or loss realised today (negative for a loss)
   * @param lossLimit loss in quote currency at which the day locks
   * @param tradesToday trades entered today
   * @param maxTrades trades allowed per day
   * @param openPositions trades open now
   * @param maxOpenPositions trades allowed open at once
   * @param lossStreak losses in a row, newest first
   * @param lossStreakLimit losses in a row that start a break
   * @param cooldownUntil end of the current break; {@code null} when none
   * @param nextEvent title of the high-impact event causing a blackout; {@code null} when none
   */
  public record Meters(
      BigDecimal equityAtReset,
      BigDecimal pnlToday,
      BigDecimal lossLimit,
      int tradesToday,
      int maxTrades,
      int openPositions,
      int maxOpenPositions,
      int lossStreak,
      int lossStreakLimit,
      Instant cooldownUntil,
      String nextEvent) {}
}
