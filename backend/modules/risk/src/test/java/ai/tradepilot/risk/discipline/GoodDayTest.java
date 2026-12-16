package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Tests "protect a good day" (ADR-0068): half size or stop once today's gain reaches the level. */
class GoodDayTest extends DisciplineFixture {

  @Test
  void belowTheLevelNothingChanges() {
    ledger.close("150", NOW.minus(Duration.ofHours(1)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.ACTIVE);
    assertThat(status.goodDay().on()).isTrue();
    assertThat(status.goodDay().target()).isEqualByComparingTo("200.00");
    assertThat(status.goodDay().protectedNow()).isFalse();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("3");
  }

  @Test
  void aGoodDayHalvesTheRiskAndKeepsItHalfUntilMidnight() {
    ledger.close("250", NOW.minus(Duration.ofHours(1)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.ACTIVE);
    assertThat(status.goodDay().halfSize()).isTrue();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("1.5");
    assertThat(repository.events)
        .singleElement()
        .satisfies(e -> assertThat(e.type()).isEqualTo(DisciplineEventType.GOOD_DAY_PROTECTED));

    // A later loss gives some back: still half size, and the event is not written twice.
    ledger.close("-100", NOW.minus(Duration.ofMinutes(10)));
    DisciplineStatus later = engine.evaluate(USER);
    assertThat(later.settings().riskPct()).isEqualByComparingTo("1.5");
    assertThat(repository.events).hasSize(1);

    // The next day starts at full size.
    clock.set(NEXT_RESET.plusSeconds(1));
    assertThat(engine.evaluate(USER).settings().riskPct()).isEqualByComparingTo("3");
  }

  @Test
  void stopModeLocksTheDayWithAPlainReason() {
    engine.profile(USER);
    repository.updateSetting(USER, DisciplineSetting.GOOD_DAY_STOP, BigDecimal.ONE, NOW);
    ledger.close("210", NOW.minus(Duration.ofHours(1)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);
    assertThat(status.until()).isEqualTo(NEXT_RESET);
    assertThat(status.reasons().getFirst())
        .startsWith("Good day protected")
        .contains("$200.00")
        .doesNotContainIgnoringCase("guarantee");
  }

  @Test
  void zeroTurnsItOff() {
    engine.profile(USER);
    repository.updateSetting(USER, DisciplineSetting.GOOD_DAY_PCT, BigDecimal.ZERO, NOW);
    ledger.close("900", NOW.minus(Duration.ofHours(1)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.goodDay().on()).isFalse();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("3");
  }

  @Test
  void turningItOnTightensAndTurningItOffLoosens() {
    DisciplineSetting s = DisciplineSetting.GOOD_DAY_PCT;
    assertThat(s.isTightening(BigDecimal.ZERO, new BigDecimal("2"))).isTrue();
    assertThat(s.isTightening(new BigDecimal("2"), BigDecimal.ZERO)).isFalse();
    assertThat(s.isTightening(new BigDecimal("3"), new BigDecimal("2"))).isTrue();
    assertThat(s.isTightening(new BigDecimal("2"), new BigDecimal("3"))).isFalse();
    assertThat(DisciplineSetting.GOOD_DAY_STOP.isTightening(BigDecimal.ZERO, BigDecimal.ONE))
        .isTrue();
  }
}
