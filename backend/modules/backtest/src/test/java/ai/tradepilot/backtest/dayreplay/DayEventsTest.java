package ai.tradepilot.backtest.dayreplay;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The day replay's timeline in plain words (ADR-0066). */
class DayEventsTest {

  static final Instant FROM = Instant.parse("2026-12-13T18:30:00Z"); // 14 Dec 00:00 IST
  static final Instant TO = FROM.plusSeconds(24 * 3600);

  @Test
  void aFiredPlanBecomesPlanTriggerEntryTargetAndExitInOrder() {
    DayPlan plan = plan(7, "FIRED", at(60), at(90), null, false);
    DayTrade trade =
        new DayTrade(
            3,
            "LONG",
            "CLOSED",
            new BigDecimal("2650"),
            new BigDecimal("2650.4"),
            new BigDecimal("2642"),
            new BigDecimal("2662"),
            new BigDecimal("24"),
            "TAKE_PROFIT",
            at(90),
            at(91),
            at(140),
            7L);
    DayTargetHit hit = new DayTargetHit(3, at(120), "Target 1 (2658) reached at 2658.2.");

    List<DayEvent> events = DayEvents.build(List.of(plan), List.of(trade), List.of(hit), FROM, TO);

    assertThat(events)
        .extracting(DayEvent::kind)
        .containsExactly(
            DayEvent.Kind.PLAN,
            DayEvent.Kind.TRIGGER,
            DayEvent.Kind.ENTRY,
            DayEvent.Kind.TARGET,
            DayEvent.Kind.EXIT);
    assertThat(events.getFirst().text())
        .startsWith("AI plan: Buy if the price reaches 2650; stop 2642, targets 2658 / 2666 / 2675")
        .endsWith("Buyers held 2648.");
    assertThat(events.get(3).text()).startsWith("Target 1 (2658) reached at 2658.2");
    assertThat(events.get(3).price()).isEqualTo(2658.2);
    assertThat(events.getLast().text()).isEqualTo("Buy took profit at 2662: +$24.00.");
  }

  @Test
  void endedPlansAndMissedEntriesAreExplained() {
    DayTrade missed =
        new DayTrade(
            4,
            "SHORT",
            "EXPIRED",
            new BigDecimal("2655"),
            null,
            new BigDecimal("2660"),
            null,
            null,
            null,
            at(200),
            null,
            at(205),
            null);

    List<DayEvent> events =
        DayEvents.build(
            List.of(plan(8, "EXPIRED", at(10), at(70), "Price ran away (not chasing).", false)),
            List.of(missed),
            List.of(),
            FROM,
            TO);

    assertThat(events)
        .extracting(DayEvent::text)
        .contains(
            "Plan expired without the trigger. Price ran away (not chasing).",
            "Sell entry at 2655 not filled; order cancelled.");
  }

  @Test
  void momentsOutsideTheDayAreLeftOut() {
    DayPlan yesterday = plan(9, "REPLACED", FROM.minusSeconds(600), at(5), null, true);

    List<DayEvent> events = DayEvents.build(List.of(yesterday), List.of(), List.of(), FROM, TO);

    assertThat(events)
        .singleElement()
        .extracting(DayEvent::kind)
        .isEqualTo(DayEvent.Kind.PLAN_ENDED);
  }

  static Instant at(int minutes) {
    return FROM.plusSeconds(minutes * 60L);
  }

  static DayPlan plan(
      long id, String status, Instant created, Instant closed, String detail, boolean reEntry) {
    return new DayPlan(
        id,
        "XAUTUSD",
        Direction.LONG,
        "BREAKOUT",
        4,
        2650,
        2642,
        2658,
        2666,
        2675,
        3,
        "Buyers held 2648.",
        created,
        created.plusSeconds(4 * 3600),
        status,
        closed,
        detail,
        reEntry);
  }
}
