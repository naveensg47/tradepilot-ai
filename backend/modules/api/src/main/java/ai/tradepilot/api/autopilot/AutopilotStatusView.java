package ai.tradepilot.api.autopilot;

import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.risk.discipline.DisciplineEvent;
import ai.tradepilot.risk.discipline.DisciplineStatus;
import ai.tradepilot.risk.discipline.DrawdownBrake;
import ai.tradepilot.risk.quiet.HolidayStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The Autopilot page header: where the account stands, why, until when, and today's meters.
 *
 * @param mode {@code PAPER} (allowed signals become paper trades) or {@code EXCHANGE} (allowed
 *     signals are sent to the exchange as bracket orders, Phase 2c, ADR-0024)
 * @param state ACTIVE, COOLDOWN, BLACKOUT, PAUSED, LOCKED_FOR_DAY or KILLED
 * @param reasons every reason new trades are blocked, plain words; empty when active
 * @param until when the state is expected to end; null when open-ended
 * @param meters today's counters against their limits
 * @param latency feed health from the latency watchdog
 * @param killedAt when the kill switch was pressed; null when not killed
 * @param resumeAt when trading resumes after a kill; null until a resume is requested
 * @param nextReset next daily reset (00:00 IST)
 * @param recentEvents newest discipline events, newest first
 * @param sleep whether sleep mode's safer limits apply now, and until when (ADR-0052)
 * @param goodDay today against the good-day level (ADR-0072)
 * @param recovery the balance against its best, and whether Recovery mode halves size (ADR-0110)
 * @param holiday the market holiday running now (ADR-0119), or null on a normal day
 * @param keepAwake whether the app keeps this computer awake, and when it last slept (ADR-0133)
 */
public record AutopilotStatusView(
    String mode,
    String state,
    List<String> reasons,
    Instant until,
    DisciplineStatus.Meters meters,
    LatencyView latency,
    Instant killedAt,
    Instant resumeAt,
    Instant nextReset,
    List<EventView> recentEvents,
    SleepView sleep,
    GoodDayView goodDay,
    RecoveryView recovery,
    HolidayView holiday,
    KeepAwakeView keepAwake) {

  /**
   * Converts a status, the newest events and the trading mode.
   *
   * @param s the discipline status
   * @param events newest events
   * @param mode the trading mode
   * @param signalRiskPct risk each signal asks for, percent of balance
   * @param keepAwake whether the computer is kept awake
   */
  static AutopilotStatusView from(
      DisciplineStatus s,
      List<DisciplineEvent> events,
      TradingMode mode,
      BigDecimal signalRiskPct,
      KeepAwakeView keepAwake) {
    BigDecimal tradeRisk = s.tradeRiskPct(signalRiskPct);
    return new AutopilotStatusView(
        mode.name(),
        s.state().name(),
        s.reasons(),
        s.until(),
        s.meters(),
        LatencyView.from(s.feed()),
        s.killedAt(),
        s.resumeAt(),
        s.nextReset(),
        events.stream().map(EventView::from).toList(),
        s.sleep() == null
            ? new SleepView(false, null)
            : new SleepView(s.sleep().asleep(), s.sleep().until()),
        GoodDayView.from(s, tradeRisk),
        RecoveryView.from(s, tradeRisk),
        HolidayView.from(s.holiday()),
        keepAwake);
  }

  /**
   * A market holiday and what the autopilot does on it (ADR-0119).
   *
   * @param name the holiday, for example {@code Christmas Eve}
   * @param action {@code HALF_SIZE} or {@code PAUSE}
   * @param startsAt when its trading day starts
   * @param endsAt when its trading day ends
   */
  public record HolidayView(String name, String action, Instant startsAt, Instant endsAt) {

    /** Converts a holiday; {@code null} stays {@code null}. */
    static HolidayView from(HolidayStatus h) {
      return h == null
          ? null
          : new HolidayView(h.name(), h.action().name(), h.startsAt(), h.endsAt());
    }
  }

  /**
   * The drawdown brake right now (ADR-0110), for the Recovery mode card on Home.
   *
   * @param on whether the brake is on
   * @param brakePct fall from the best balance, in percent, that starts Recovery mode; null when
   *     off
   * @param recovering whether Recovery mode halves the risk per trade now
   * @param peak best realised balance the fall is measured from; null when off
   * @param balance balance now; null when off
   * @param fallPct how far the balance is below its best now, in percent; null when off
   * @param recoverAt balance at which Recovery mode ends; null when not recovering
   * @param riskPct the most a new trade risks now, percent of balance (ADR-0127)
   */
  public record RecoveryView(
      boolean on,
      BigDecimal brakePct,
      boolean recovering,
      BigDecimal peak,
      BigDecimal balance,
      BigDecimal fallPct,
      BigDecimal recoverAt,
      BigDecimal riskPct) {

    /** Converts the status's drawdown view. */
    static RecoveryView from(DisciplineStatus s, BigDecimal tradeRisk) {
      DrawdownBrake.Drawdown d = s.drawdown();
      return new RecoveryView(
          d.on(),
          d.brakePct(),
          d.recovering(),
          d.peak(),
          d.balance(),
          d.fallPct(),
          d.recoverAt(),
          tradeRisk);
    }
  }

  /**
   * Protect a good day right now (ADR-0072), for the Autopilot page.
   *
   * @param on whether the rule is on
   * @param target today's gain at which the day is protected, in money; null when off
   * @param protectedNow whether today reached it (holds until midnight)
   * @param action {@code HALF_SIZE} or {@code STOP}: what protection does
   * @param riskPct the most a new trade risks now, percent of balance (ADR-0127)
   */
  public record GoodDayView(
      boolean on, BigDecimal target, boolean protectedNow, String action, BigDecimal riskPct) {

    /** Converts the status's good-day view. */
    static GoodDayView from(DisciplineStatus s, BigDecimal tradeRisk) {
      DisciplineStatus.GoodDay g = s.goodDay();
      return new GoodDayView(
          g.on(), g.target(), g.protectedNow(), g.stops() ? "STOP" : "HALF_SIZE", tradeRisk);
    }
  }

  /**
   * Sleep mode right now, for the top-bar badge.
   *
   * @param asleep whether the safer limits apply
   * @param until when this sleep ends; null when awake
   */
  public record SleepView(boolean asleep, Instant until) {}

  /**
   * Latency watchdog snapshot (ADR-0020).
   *
   * @param state HEALTHY or PAUSED
   * @param reason why it is paused, null when healthy
   * @param p95Ms 95th percentile lag over the last 10 s, null when no prices arrived
   * @param lastTickAgeMs per symbol, milliseconds since its last price
   * @param resumesAt when entries resume if it stays healthy, null unless recovering
   */
  public record LatencyView(
      String state, String reason, Long p95Ms, Map<String, Long> lastTickAgeMs, Instant resumesAt) {

    /** Converts a watchdog snapshot. */
    static LatencyView from(FeedHealth h) {
      return new LatencyView(
          h.state().name(), h.reason(), h.p95LagMs(), h.lastTickAgeMs(), h.resumesAt());
    }
  }

  /**
   * One discipline event.
   *
   * @param type STATE_CHANGED, KILL, RESUME_REQUESTED, RESUMED or a SETTING_* type
   * @param reason state entered or setting key
   * @param detail plain-language explanation
   * @param at when it happened
   */
  public record EventView(String type, String reason, String detail, Instant at) {

    /** Converts an event. */
    static EventView from(DisciplineEvent e) {
      return new EventView(e.type().name(), e.reason(), e.detail(), e.occurredAt());
    }
  }
}
