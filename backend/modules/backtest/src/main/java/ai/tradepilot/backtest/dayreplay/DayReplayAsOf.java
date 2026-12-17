package ai.tradepilot.backtest.dayreplay;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Cuts a replayed day to what was known at one moment (R17, ADR-0088). Pure, no I/O.
 *
 * <p>Nothing that happened after the moment survives: candles that had not closed, plans not yet
 * armed, trades not yet sent and events still to come are dropped; a plan or trade that was still
 * running loses its ending (status, close time, exit, result); and a plan's "what if left to
 * expiry" result is removed, because working it out reads later candles. What is left is the
 * evidence a trader could have had at that moment.
 */
public final class DayReplayAsOf {

  /** Status shown for a trade sent but not yet filled at the moment. */
  static final String PENDING = "WAITING_FOR_ENTRY";

  private DayReplayAsOf() {}

  /**
   * The day as it stood at {@code at}.
   *
   * @param day the full day
   * @param at the moment; before the day's start gives an empty day, after its end the whole day
   *     without hypothetical results
   * @return the cut day
   */
  public static DayReplay cut(DayReplay day, Instant at) {
    long barSeconds = "5m".equals(day.candleSize()) ? 300 : 60;
    long atSecond = at.getEpochSecond();
    List<DayReplay.Bar> candles =
        day.candles().stream().filter(b -> b.time() + barSeconds <= atSecond).toList();
    List<DayReplay.PlanView> plans =
        day.plans().stream()
            .filter(p -> !p.plan().createdAt().isAfter(at))
            .map(p -> new DayReplay.PlanView(plan(p.plan(), at), null, null))
            .toList();
    List<DayTrade> trades =
        day.trades().stream()
            .filter(t -> !t.createdAt().isAfter(at))
            .map(t -> trade(t, at))
            .toList();
    List<DayEvent> events = day.events().stream().filter(e -> !e.at().isAfter(at)).toList();
    Instant to = day.to().isAfter(at) ? at : day.to();
    String when = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of(day.zone())).format(at);
    String note =
        "As of "
            + when
            + ": only what was known then is shown; results of later candles are hidden."
            + (day.note() == null ? "" : " " + day.note());
    return new DayReplay(
        day.symbol(),
        day.date(),
        day.zone(),
        day.from(),
        to,
        day.candleSize(),
        candles,
        plans,
        trades,
        events,
        note);
  }

  /** A plan as it stood: still waiting if it ended later. */
  static DayPlan plan(DayPlan p, Instant at) {
    if (p.closedAt() == null || !p.closedAt().isAfter(at)) {
      return p;
    }
    return new DayPlan(
        p.id(),
        p.symbol(),
        p.direction(),
        p.setupType(),
        p.conviction(),
        p.trigger(),
        p.stop(),
        p.target1(),
        p.target2(),
        p.target3(),
        p.atr(),
        p.reason(),
        p.createdAt(),
        p.expiresAt(),
        "WAITING",
        null,
        null,
        p.reEntry());
  }

  /** A trade as it stood: no fill if it filled later, no exit if it closed later. */
  static DayTrade trade(DayTrade t, Instant at) {
    boolean closedBy = t.closedAt() != null && !t.closedAt().isAfter(at);
    if (closedBy) {
      return t;
    }
    boolean openedBy = t.openedAt() != null && !t.openedAt().isAfter(at);
    BigDecimal entry = openedBy ? t.entryPrice() : null;
    return new DayTrade(
        t.id(),
        t.direction(),
        openedBy ? "OPEN" : PENDING,
        t.plannedEntry(),
        entry,
        t.stopPrice(),
        null,
        null,
        null,
        t.createdAt(),
        openedBy ? t.openedAt() : null,
        null,
        t.planId());
  }
}
