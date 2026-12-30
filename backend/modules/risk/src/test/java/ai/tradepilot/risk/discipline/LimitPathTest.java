package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** One setting at a time through the write service, reset and typed engine accessors. */
class LimitPathTest extends DisciplineFixture {
  @ParameterizedTest
  @EnumSource(DisciplineSetting.class)
  void manualChangesOnlyAffectTheIntendedLimit(DisciplineSetting field) {
    var service =
        new DisciplineSettingsService(engine, repository, DisciplineProperties.defaults(), clock);
    var original = service.view(USER).settings();
    var tighter =
        switch (field) {
          case GOOD_DAY_PCT, DRAWDOWN_BRAKE_PCT -> BigDecimal.ONE;
          case GOOD_DAY_STOP,
              MIN_CHECKLIST_SCORE,
              BLACKOUT_BEFORE_MINUTES,
              BLACKOUT_AFTER_MINUTES,
              COOLDOWN_MINUTES ->
              field.max();
          default -> field.min();
        };
    var change = service.update(USER, Map.of(field, tighter));
    assertThat(change.tightened()).containsExactly(field);
    var expected = original.with(field, tighter);
    assertThat(service.view(USER).settings()).isEqualTo(expected);
    assertThat(read(expected, field)).isEqualByComparingTo(tighter);
    var waiting = service.update(USER, Map.of(field, original.get(field)));
    assertThat(waiting.pending()).hasSize(1);
    assertThat(service.view(USER).settings()).isEqualTo(expected);
    clock.set(NEXT_RESET.plusSeconds(1));
    engine.evaluate(USER);
    assertThat(service.view(USER).settings()).isEqualTo(original);
  }

  private static BigDecimal read(DisciplineSettings s, DisciplineSetting field) {
    return switch (field) {
      case DAILY_LOSS_PCT -> s.dailyLossPct();
      case MAX_TRADES_PER_DAY -> BigDecimal.valueOf(s.maxTradesPerDay());
      case MAX_OPEN_POSITIONS -> BigDecimal.valueOf(s.maxOpenPositions());
      case LOSS_STREAK -> BigDecimal.valueOf(s.lossStreak());
      case COOLDOWN_MINUTES -> BigDecimal.valueOf(s.cooldownMinutes());
      case RISK_PCT -> s.riskPct();
      case MAX_LEVERAGE -> s.maxLeverage();
      case BLACKOUT_BEFORE_MINUTES -> BigDecimal.valueOf(s.blackoutBeforeMinutes());
      case BLACKOUT_AFTER_MINUTES -> BigDecimal.valueOf(s.blackoutAfterMinutes());
      case MIN_CHECKLIST_SCORE -> BigDecimal.valueOf(s.minChecklistScore());
      case GOOD_DAY_PCT -> s.goodDayPct();
      case GOOD_DAY_STOP -> s.goodDayStops() ? BigDecimal.ONE : BigDecimal.ZERO;
      case DRAWDOWN_BRAKE_PCT -> s.drawdownBrakePct();
    };
  }
}
