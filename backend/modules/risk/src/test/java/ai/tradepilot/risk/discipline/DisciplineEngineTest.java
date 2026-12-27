package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.marketdata.health.FeedHealthState;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Tests each discipline state, its priority and its logging (HLD "Discipline layer"). */
class DisciplineEngineTest extends DisciplineFixture {

  @Test
  void freshAccountIsActive() {
    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.ACTIVE);
    assertThat(status.reasons()).isEmpty();
    assertThat(status.lastReset()).isEqualTo(LAST_RESET);
    assertThat(status.nextReset()).isEqualTo(NEXT_RESET);
    assertThat(repository.events).isEmpty();
  }

  @Test
  void dailyLossLimitLocksUntilTheResetEvenIfTheDayImproves() {
    ledger.close("-200", NOW.minus(Duration.ofHours(3)));
    ledger.close("-120", NOW.minus(Duration.ofHours(2)));

    DisciplineStatus locked = engine.evaluate(USER);

    assertThat(locked.state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);
    assertThat(locked.until()).isEqualTo(NEXT_RESET);
    assertThat(locked.meters().lossLimit()).isEqualByComparingTo("300.00");
    assertThat(repository.events)
        .singleElement()
        .satisfies(e -> assertThat(e.reason()).isEqualTo("LOCKED_FOR_DAY"));

    // A paper trade closing in profit later does not unlock the day.
    ledger.close("500", NOW.minus(Duration.ofMinutes(1)));
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);

    // The next reset unlocks.
    clock.set(NEXT_RESET.plusSeconds(1));
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.ACTIVE);
  }

  @Test
  void usingAllTradesLocksTheDay() {
    for (int i = 0; i < 4; i++) {
      ledger.entries.add(NOW.minus(Duration.ofHours(i + 1)));
    }

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);
    assertThat(status.reasons().getFirst()).contains("All 4 trades");
  }

  /** ADR-0053: the fourth entry never filled, so the day's last trade is free again. */
  @Test
  void anEntryThatNeverFilledGivesTheLastTradeOfTheDayBack() {
    for (int i = 0; i < 4; i++) {
      ledger.entries.add(NOW.minus(Duration.ofHours(i + 1)));
    }
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);

    ledger.entries.removeLast();

    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.ACTIVE);
    ledger.entries.add(NOW);
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);
  }

  /** A loss limit reached while the trades were used up still ends the day. */
  @Test
  void theLossLimitHoldsEvenWhenTheDayWasLockedForItsTradesFirst() {
    for (int i = 0; i < 4; i++) {
      ledger.entries.add(NOW.minus(Duration.ofHours(i + 1)));
    }
    engine.evaluate(USER);
    ledger.close("-320", NOW.minus(Duration.ofMinutes(20)));
    engine.evaluate(USER);
    ledger.close("200", NOW.minus(Duration.ofMinutes(10)));
    ledger.entries.removeLast();

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);
    assertThat(status.reasons().getFirst()).contains("reached earlier");
  }

  @Test
  void twoLossesInARowStartASixtyMinuteBreak() {
    ledger.close("-50", NOW.minus(Duration.ofMinutes(50)));
    ledger.close("-50", NOW.minus(Duration.ofMinutes(20)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.COOLDOWN);
    assertThat(status.until()).isEqualTo(NOW.plus(Duration.ofMinutes(40)));
    assertThat(status.meters().lossStreak()).isEqualTo(2);

    clock.set(NOW.plus(Duration.ofMinutes(41)));
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.ACTIVE);
  }

  @Test
  void aWinBreaksTheStreak() {
    ledger.close("-50", NOW.minus(Duration.ofMinutes(50)));
    ledger.close("80", NOW.minus(Duration.ofMinutes(30)));
    ledger.close("-50", NOW.minus(Duration.ofMinutes(20)));

    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.ACTIVE);
  }

  @Test
  void highImpactEventWithinThirtyMinutesIsABlackout() {
    when(calendar.highImpactBetween(any(), any()))
        .thenReturn(List.of(highImpact("US CPI", NOW.plus(Duration.ofMinutes(20)))));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.BLACKOUT);
    assertThat(status.until()).isEqualTo(NOW.plus(Duration.ofMinutes(50)));
    assertThat(status.meters().nextEvent()).isEqualTo("US CPI");
  }

  @Test
  void laggingFeedPauses() {
    when(watchdog.health())
        .thenReturn(
            new FeedHealth(
                FeedHealthState.PAUSED, "Prices arrive 1500 ms late", NOW, 1500L, Map.of(), null));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.PAUSED);
    assertThat(status.reasons().getFirst()).contains("1500 ms");
  }

  @Test
  void exchangeMismatchPausesUntilItClears() {
    syncProblems.put(USER, "Your BTCUSD trade has no stop-loss on Delta.");

    DisciplineStatus paused = engine.evaluate(USER);
    syncProblems.clear();
    DisciplineStatus cleared = engine.evaluate(USER);

    assertThat(paused.state()).isEqualTo(DisciplineState.PAUSED);
    assertThat(paused.reasons().getFirst()).contains("no stop-loss on Delta");
    assertThat(cleared.state()).isEqualTo(DisciplineState.ACTIVE);
  }

  @Test
  void strongestStateWinsAndEveryReasonIsListed() {
    ledger.close("-200", NOW.minus(Duration.ofMinutes(50)));
    ledger.close("-200", NOW.minus(Duration.ofMinutes(20)));
    when(calendar.highImpactBetween(any(), any()))
        .thenReturn(List.of(highImpact("FOMC", NOW.plus(Duration.ofMinutes(10)))));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);
    assertThat(status.reasons()).hasSize(3);
  }

  @Test
  void eachChangeOfStateIsLoggedOnce() {
    ledger.close("-50", NOW.minus(Duration.ofMinutes(50)));
    ledger.close("-50", NOW.minus(Duration.ofMinutes(20)));

    engine.evaluate(USER);
    engine.evaluate(USER);
    clock.set(NOW.plus(Duration.ofHours(1)));
    engine.evaluate(USER);

    assertThat(repository.events)
        .extracting(DisciplineEvent::reason)
        .containsExactly("COOLDOWN", "ACTIVE");
  }

  @Test
  void dueLooseningAppliesAtTheReset() {
    engine.evaluate(USER);
    repository.insertPending(
        new PendingSettingChange(
            0,
            USER,
            DisciplineSetting.MAX_TRADES_PER_DAY,
            new java.math.BigDecimal("4"),
            new java.math.BigDecimal("6"),
            NOW,
            NEXT_RESET));

    assertThat(engine.profile(USER).settings().maxTradesPerDay()).isEqualTo(4);

    clock.set(NEXT_RESET);
    assertThat(engine.profile(USER).settings().maxTradesPerDay()).isEqualTo(6);
    assertThat(repository.pending).isEmpty();
  }

  @Test
  void resetZoneMidnightIsUsed() {
    assertThat(
            DailyReset.last(
                Instant.parse("2026-12-08T18:29:59Z"), java.time.ZoneId.of("Asia/Kolkata")))
        .isEqualTo(LAST_RESET);
    assertThat(DailyReset.last(NEXT_RESET, java.time.ZoneId.of("Asia/Kolkata")))
        .isEqualTo(NEXT_RESET);
  }
}
