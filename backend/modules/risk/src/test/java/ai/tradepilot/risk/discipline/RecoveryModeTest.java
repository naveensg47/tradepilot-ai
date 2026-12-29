package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Tests Recovery mode in the engine (ADR-0110): half size across days, logged once each way. */
class RecoveryModeTest extends DisciplineFixture {

  @Test
  void aFallAcrossDaysHalvesTheRiskAndLogsItOnce() {
    // Two days ago up 400, yesterday down 520: 5% below the best balance.
    ledger.close("400", NOW.minus(Duration.ofDays(2)));
    ledger.close("-520", NOW.minus(Duration.ofDays(1)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.ACTIVE);
    assertThat(status.drawdown().recovering()).isTrue();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("1.5");
    engine.evaluate(USER);
    assertThat(repository.events)
        .filteredOn(e -> e.type() == DisciplineEventType.RECOVERY_MODE_ON)
        .singleElement()
        .satisfies(e -> assertThat(e.detail()).contains("below its best").contains("$10140.00"));
  }

  @Test
  void winningHalfBackEndsItAndFullSizeReturns() {
    ledger.close("400", NOW.minus(Duration.ofDays(2)));
    ledger.close("-520", NOW.minus(Duration.ofDays(1)));
    engine.evaluate(USER);
    // Good-day protection off, so today's win shows only the brake ending.
    repository.updateSetting(USER, DisciplineSetting.GOOD_DAY_PCT, BigDecimal.ZERO, NOW);

    ledger.close("300", NOW.minus(Duration.ofMinutes(5)));
    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.drawdown().recovering()).isFalse();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("3");
    assertThat(repository.events)
        .filteredOn(e -> e.type() == DisciplineEventType.RECOVERY_MODE_OFF)
        .hasSize(1);
  }

  @Test
  void anEstimatedBalanceNeverSwitchesRecoveryModeOff() {
    // 29 Dec 2026: right after a start the balance read $10,000 and Recovery mode went off.
    ledger.startEquity = new BigDecimal("200");
    ledger.close("-30", NOW.minus(Duration.ofDays(1)));
    engine.evaluate(USER);

    ledger.startEquity = new BigDecimal("10000");
    ledger.equityKnown = false;
    engine.evaluate(USER);
    assertThat(repository.events)
        .extracting(DisciplineEvent::type)
        .containsOnlyOnce(DisciplineEventType.RECOVERY_MODE_ON)
        .doesNotContain(DisciplineEventType.RECOVERY_MODE_OFF);
  }

  @Test
  void recoveryAndAGoodDayStack() {
    ledger.close("400", NOW.minus(Duration.ofDays(3)));
    ledger.close("-1200", NOW.minus(Duration.ofDays(2)));
    // Today +200: a good day (2% of 9,200 = 184) while still recovering.
    ledger.close("200", NOW.minus(Duration.ofHours(1)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.drawdown().recovering()).isTrue();
    assertThat(status.goodDay().halfSize()).isTrue();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("0.75");
  }

  @Test
  void zeroTurnsItOff() {
    engine.profile(USER);
    repository.updateSetting(USER, DisciplineSetting.DRAWDOWN_BRAKE_PCT, BigDecimal.ZERO, NOW);
    ledger.close("-900", NOW.minus(Duration.ofDays(1)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.drawdown().on()).isFalse();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("3");
  }

  @Test
  void turningItOnTightensAndOffLoosens() {
    DisciplineSetting s = DisciplineSetting.DRAWDOWN_BRAKE_PCT;
    assertThat(s.isTightening(BigDecimal.ZERO, new BigDecimal("5"))).isTrue();
    assertThat(s.isTightening(new BigDecimal("5"), new BigDecimal("3"))).isTrue();
    assertThat(s.isTightening(new BigDecimal("5"), BigDecimal.ZERO)).isFalse();
    assertThat(s.isTightening(new BigDecimal("5"), new BigDecimal("50"))).isFalse();
  }
}
