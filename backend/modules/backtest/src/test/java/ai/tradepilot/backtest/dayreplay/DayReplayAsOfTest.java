package ai.tradepilot.backtest.dayreplay;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests {@link DayReplayAsOf} and {@link PlanComparison} (R17). */
class DayReplayAsOfTest {

  private static final Instant START = Instant.parse("2026-12-14T00:00:00Z");
  private static final Instant AT = START.plusSeconds(3600); // 01:00

  private static DayPlan plan(long id, Instant created, String status, Instant closed) {
    return new DayPlan(
        id,
        "XAUTUSD",
        Direction.LONG,
        "BREAKOUT",
        3,
        100,
        95,
        110,
        0,
        0,
        2,
        "r",
        created,
        created.plusSeconds(7200),
        status,
        closed,
        closed == null ? null : "ended",
        false);
  }

  private static DayTrade trade(
      long id, Instant created, Instant opened, Instant closed, String exit, Long planId) {
    return new DayTrade(
        id,
        "LONG",
        closed == null ? "OPEN" : "CLOSED",
        new BigDecimal("100"),
        opened == null ? null : new BigDecimal("100"),
        new BigDecimal("97"),
        exit == null ? null : new BigDecimal(exit),
        exit == null ? null : new BigDecimal("12.5"),
        exit == null ? null : "TARGET",
        created,
        opened,
        closed,
        planId);
  }

  /**
   * A day with 1m candles every minute for three hours and plans, trades and events around 01:00.
   */
  private static DayReplay day() {
    List<DayReplay.Bar> bars = new ArrayList<>();
    for (int m = 0; m < 180; m++) {
      long t = START.getEpochSecond() + 60L * m;
      bars.add(new DayReplay.Bar(t, 100, 101, 99, 100));
    }
    Instant early = START.plusSeconds(600);
    Instant late = START.plusSeconds(5400);
    List<DayReplay.PlanView> plans =
        List.of(
            new DayReplay.PlanView(plan(1, early, "FIRED", START.plusSeconds(1800)), "WIN", 2.0),
            new DayReplay.PlanView(
                plan(2, early, "EXPIRED", late),
                "LOSS",
                -1.0,
                new ShadowRetest("RETEST", late, 100.0)),
            new DayReplay.PlanView(plan(3, late, "WAITING", null), "NOT_TRIGGERED", null));
    List<DayTrade> trades =
        List.of(
            // Filled before AT, closed after: exit and result hidden.
            trade(10, START.plusSeconds(1800), START.plusSeconds(1810), late, "110", 1L),
            // Sent before AT, filled after: no fill shown.
            trade(11, START.plusSeconds(3000), START.plusSeconds(4000), null, null, null),
            // Sent after AT: gone.
            trade(12, late, late, null, null, 3L));
    List<DayEvent> events =
        List.of(
            new DayEvent(early, DayEvent.Kind.PLAN, 100.0, "armed", 1L, null),
            new DayEvent(late, DayEvent.Kind.EXIT, 110.0, "closed", 1L, 10L));
    return new DayReplay(
        "XAUTUSD",
        LocalDate.of(2026, 12, 14),
        "UTC",
        START,
        START.plusSeconds(86_400),
        "1m",
        bars,
        plans,
        trades,
        events,
        null);
  }

  @Test
  void noCandleCloseAfterTheMoment() {
    DayReplay cut = DayReplayAsOf.cut(day(), AT.plusSeconds(30)); // 01:00:30

    assertThat(cut.candles()).hasSize(60); // 00:00 .. 00:59; 01:00 still forming
    assertThat(cut.candles())
        .allSatisfy(b -> assertThat(b.time() + 60).isLessThanOrEqualTo(AT.getEpochSecond() + 30));
    assertThat(cut.to()).isEqualTo(AT.plusSeconds(30));
    assertThat(cut.note()).startsWith("As of 01:00");
  }

  @Test
  void plansShowOnlyWhatWasKnownAndNoHypothetical() {
    DayReplay cut = DayReplayAsOf.cut(day(), AT);

    assertThat(cut.plans()).extracting(v -> v.plan().id()).containsExactly(1L, 2L);
    assertThat(cut.plans()).allSatisfy(v -> assertThat(v.shadow()).isNull());
    assertThat(cut.plans()).allSatisfy(v -> assertThat(v.whatIf()).isNull());
    assertThat(cut.plans()).allSatisfy(v -> assertThat(v.whatIfR()).isNull());
    assertThat(cut.plans().get(0).plan().status()).isEqualTo("FIRED");
    DayPlan stillWaiting = cut.plans().get(1).plan();
    assertThat(stillWaiting.status()).isEqualTo("WAITING");
    assertThat(stillWaiting.closedAt()).isNull();
    assertThat(stillWaiting.closedDetail()).isNull();
  }

  @Test
  void tradesLoseFutureFillsAndExits() {
    DayReplay cut = DayReplayAsOf.cut(day(), AT);

    assertThat(cut.trades()).extracting(DayTrade::id).containsExactly(10L, 11L);
    DayTrade open = cut.trades().get(0);
    assertThat(open.status()).isEqualTo("OPEN");
    assertThat(open.entryPrice()).isEqualByComparingTo("100");
    assertThat(open.exitPrice()).isNull();
    assertThat(open.pnl()).isNull();
    assertThat(open.closedAt()).isNull();
    DayTrade sent = cut.trades().get(1);
    assertThat(sent.status()).isEqualTo(DayReplayAsOf.PENDING);
    assertThat(sent.openedAt()).isNull();
    assertThat(sent.entryPrice()).isNull();
    assertThat(cut.events()).extracting(DayEvent::kind).containsExactly(DayEvent.Kind.PLAN);
  }

  @Test
  void beforeTheDayIsEmpty() {
    DayReplay cut = DayReplayAsOf.cut(day(), START.minusSeconds(1));
    assertThat(cut.candles()).isEmpty();
    assertThat(cut.plans()).isEmpty();
    assertThat(cut.trades()).isEmpty();
    assertThat(cut.events()).isEmpty();
  }

  @Test
  void comparesActualWithHypotheticalPerPlan() {
    List<PlanComparison> rows = PlanComparison.of(day());

    assertThat(rows).hasSize(3);
    PlanComparison fired = rows.get(0);
    assertThat(fired.hypothetical()).isEqualTo("WIN");
    assertThat(fired.hypotheticalR()).isEqualTo(2.0);
    assertThat(fired.tradeId()).isEqualTo(10L);
    // Entry 100, plan stop 95 (the trade's trailed stop 97 is not the yardstick), exit 110: 2R.
    assertThat(fired.actualR()).isEqualTo(2.0);
    assertThat(fired.actualPnl()).isEqualByComparingTo("12.5");
    assertThat(rows.get(1).tradeId()).isNull();
    assertThat(rows.get(1).actualR()).isNull();
    // A trade still open has no actual result yet.
    assertThat(rows.get(2).tradeId()).isEqualTo(12L);
    assertThat(rows.get(2).actualR()).isNull();
  }
}
