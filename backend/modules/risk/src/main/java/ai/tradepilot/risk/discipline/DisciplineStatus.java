package ai.tradepilot.risk.discipline;

import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.risk.quiet.HolidayStatus;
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
 * @param goodDay where today stands against the good-day level (ADR-0072)
 * @param drawdown where the balance stands against its best, and whether Recovery mode halves the
 *     risk (ADR-0110)
 * @param holiday the market holiday running now and what it changes (ADR-0119), or {@code null}
 * @param sizeCut how much the safety modes shrink new trades now (ADR-0127)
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
    SleepStatus sleep,
    GoodDay goodDay,
    DrawdownBrake.Drawdown drawdown,
    HolidayStatus holiday,
    SizeCut sizeCut) {

  /** Copies the reasons; an absent good-day, drawdown or size-cut view means the rule is off. */
  public DisciplineStatus {
    reasons = List.copyOf(reasons);
    goodDay = goodDay == null ? GoodDay.OFF : goodDay;
    drawdown = drawdown == null ? DrawdownBrake.Drawdown.OFF : drawdown;
    if (sizeCut == null && settings != null) {
      sizeCut = new SizeCut(BigDecimal.ONE, settings.riskPct());
    }
  }

  /**
   * The most a new trade can really risk now: the lower of the limit in force and what signals ask
   * for, after the safety modes' cut (ADR-0127).
   *
   * @param requested risk signals ask for, percent of equity
   * @return percent of equity, or {@code null} without settings
   */
  public BigDecimal tradeRiskPct(BigDecimal requested) {
    return settings == null ? null : settings.riskPct().min(sizeCut.of(requested));
  }

  /**
   * A status without a drawdown view (brake off), as before ADR-0110.
   *
   * @param state strongest state that applies
   * @param reasons every reason that blocks new trades
   * @param until when the current state is expected to end
   * @param meters today's counters
   * @param feed latency watchdog snapshot
   * @param killedAt when the kill switch was pressed
   * @param resumeAt when trading resumes after a kill
   * @param lastReset start of today's trading day
   * @param nextReset start of the next trading day
   * @param settings limits in force
   * @param sleep whether the trader is asleep or away
   * @param goodDay where today stands against the good-day level
   */
  public DisciplineStatus(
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
      SleepStatus sleep,
      GoodDay goodDay) {
    this(
        state,
        reasons,
        until,
        meters,
        feed,
        killedAt,
        resumeAt,
        lastReset,
        nextReset,
        settings,
        sleep,
        goodDay,
        DrawdownBrake.Drawdown.OFF,
        null,
        null);
  }

  /**
   * A status without a good-day view (rule off), as before ADR-0072.
   *
   * @param state strongest state that applies
   * @param reasons every reason that blocks new trades
   * @param until when the current state is expected to end
   * @param meters today's counters
   * @param feed latency watchdog snapshot
   * @param killedAt when the kill switch was pressed
   * @param resumeAt when trading resumes after a kill
   * @param lastReset start of today's trading day
   * @param nextReset start of the next trading day
   * @param settings limits in force
   * @param sleep whether the trader is asleep or away
   */
  public DisciplineStatus(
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
    this(
        state,
        reasons,
        until,
        meters,
        feed,
        killedAt,
        resumeAt,
        lastReset,
        nextReset,
        settings,
        sleep,
        GoodDay.OFF,
        DrawdownBrake.Drawdown.OFF,
        null,
        null);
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

  /**
   * Today against the good-day level (ADR-0072). The wording never promises a profit: it only says
   * what the autopilot does once a gain has been made.
   *
   * @param target today's gain at which the day is protected, in money; {@code null} when off
   * @param protectedNow {@code true} once the level was reached today (it holds until midnight)
   * @param stops {@code true} when protection stops new trades, {@code false} when it halves size
   */
  public record GoodDay(BigDecimal target, boolean protectedNow, boolean stops) {

    /** The rule is off. */
    public static final GoodDay OFF = new GoodDay(null, false, false);

    /** Returns {@code true} when the rule is on. */
    public boolean on() {
      return target != null;
    }

    /** Returns {@code true} when the rest of today trades at half size. */
    public boolean halfSize() {
      return protectedNow && !stops;
    }
  }
}
