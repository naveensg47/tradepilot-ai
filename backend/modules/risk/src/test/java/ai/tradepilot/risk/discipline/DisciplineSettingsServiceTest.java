package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests "tighten now, loosen tomorrow" (ADR-0014). */
class DisciplineSettingsServiceTest extends DisciplineFixture {

  private DisciplineSettingsService service;

  @BeforeEach
  void setUp() {
    service =
        new DisciplineSettingsService(engine, repository, DisciplineProperties.defaults(), clock);
  }

  @Test
  void tighteningAppliesAtOnce() {
    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.DAILY_LOSS_PCT, new BigDecimal("2")));

    assertThat(r.tightened()).containsExactly(DisciplineSetting.DAILY_LOSS_PCT);
    assertThat(r.settings().dailyLossPct()).isEqualByComparingTo("2");
    assertThat(r.pending()).isEmpty();
  }

  @Test
  void looseningWaitsForTheNextReset() {
    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.MAX_TRADES_PER_DAY, new BigDecimal("8")));

    assertThat(r.settings().maxTradesPerDay()).isEqualTo(4);
    assertThat(r.pending())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.newValue()).isEqualByComparingTo("8");
          assertThat(p.appliesAt()).isEqualTo(NEXT_RESET);
        });
  }

  @Test
  void higherMinimumScoreIsATightening() {
    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.MIN_CHECKLIST_SCORE, new BigDecimal("70")));

    assertThat(r.settings().minChecklistScore()).isEqualTo(70);
  }

  @Test
  void tighteningWithdrawsAWaitingLoosening() {
    service.update(USER, Map.of(DisciplineSetting.RISK_PCT, new BigDecimal("0.4")));
    service.update(USER, Map.of(DisciplineSetting.RISK_PCT, new BigDecimal("0.8")));
    assertThat(repository.pending).hasSize(1);

    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.RISK_PCT, new BigDecimal("0.3")));

    assertThat(r.pending()).isEmpty();
    assertThat(r.settings().riskPct()).isEqualByComparingTo("0.3");
  }

  @Test
  void askingForTheCurrentValueWithdrawsTheWaitingChange() {
    service.update(USER, Map.of(DisciplineSetting.COOLDOWN_MINUTES, new BigDecimal("30")));

    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.COOLDOWN_MINUTES, new BigDecimal("60")));

    assertThat(r.pending()).isEmpty();
  }

  /** R04: saving one limit never touches another limit's waiting change. */
  @Test
  void anUnrelatedEditKeepsTheWaitingChange() {
    service.update(USER, Map.of(DisciplineSetting.MAX_TRADES_PER_DAY, new BigDecimal("8")));

    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.DAILY_LOSS_PCT, new BigDecimal("2")));

    assertThat(r.tightened()).containsExactly(DisciplineSetting.DAILY_LOSS_PCT);
    assertThat(r.pending())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.setting()).isEqualTo(DisciplineSetting.MAX_TRADES_PER_DAY);
          assertThat(p.newValue()).isEqualByComparingTo("8");
        });
  }

  /** R04: counts are whole numbers; leverage may be a fraction. */
  @Test
  void countsMustBeWholeButLeverageNeedNotBe() {
    assertThatThrownBy(() ->
            service.update(
                USER, Map.of(DisciplineSetting.MAX_TRADES_PER_DAY, new BigDecimal("2.5"))))
        .hasMessageContaining("whole number");
    assertThat(DisciplineSetting.MAX_TRADES_PER_DAY.whole()).isTrue();
    assertThat(DisciplineSetting.MAX_LEVERAGE.whole()).isFalse();
    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.MAX_LEVERAGE, new BigDecimal("2.5")));
    assertThat(r.settings().maxLeverage()).isEqualByComparingTo("2.5");
  }

  @Test
  void limitsAboveFiftyCannotBeSet() {
    assertThatThrownBy(
            () -> service.update(USER, Map.of(DisciplineSetting.RISK_PCT, new BigDecimal("60"))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("between 0.1 and 50");
    assertThatThrownBy(() ->
            service.update(
                USER, Map.of(DisciplineSetting.MAX_TRADES_PER_DAY, new BigDecimal("2.5"))))
        .hasMessageContaining("whole number");
  }

  @Test
  void goodDayTightensAtOnceAndLoosensAtReset() {
    var tight =
        service.update(
            USER,
            Map.of(
                DisciplineSetting.GOOD_DAY_PCT,
                BigDecimal.ONE,
                DisciplineSetting.GOOD_DAY_STOP,
                BigDecimal.ONE));
    assertThat(tight.settings().goodDayStops()).isTrue();
    assertThat(tight.settings().goodDayPct()).isEqualByComparingTo("1");
    var pending =
        service.update(
            USER,
            Map.of(
                DisciplineSetting.GOOD_DAY_PCT,
                BigDecimal.ZERO,
                DisciplineSetting.GOOD_DAY_STOP,
                BigDecimal.ZERO));
    assertThat(pending.pending()).hasSize(2).allMatch(p -> p.appliesAt().equals(NEXT_RESET));
    assertThat(pending.settings().goodDayStops()).isTrue();
    assertThat(pending.settings().goodDayPct()).isEqualByComparingTo("1");
    clock.set(NEXT_RESET.plusSeconds(1));
    engine.evaluate(USER);
    assertThat(service.view(USER).settings().goodDayPct()).isEqualByComparingTo("0");
    assertThat(service.view(USER).settings().goodDayStops()).isFalse();
  }
}
