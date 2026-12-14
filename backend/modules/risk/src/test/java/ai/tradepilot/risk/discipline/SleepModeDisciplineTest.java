package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.risk.sleep.SleepMode;
import ai.tradepilot.risk.sleep.SleepProperties;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * The discipline engine applies the safer sleep-mode limits while the trader is away (ADR-0052).
 */
class SleepModeDisciplineTest extends DisciplineFixture {

  private SleepMode sleep() {
    return new SleepMode(sleepRepository, SleepProperties.defaults(), clock);
  }

  @Test
  void awakeUsesTheTradersOwnLimits() {
    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.sleep().asleep()).isFalse();
    assertThat(status.settings().riskPct()).isEqualByComparingTo("3");
    assertThat(status.settings().maxOpenPositions()).isEqualTo(2);
  }

  @Test
  void asleepHalvesRiskAllowsOneTradeAndRaisesTheMinimumScore() {
    sleep().awayUntil(USER, NOW.plus(Duration.ofHours(8)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.sleep().asleep()).isTrue();
    assertThat(status.sleep().until()).isEqualTo(NOW.plus(Duration.ofHours(8)));
    assertThat(status.settings().riskPct()).isEqualByComparingTo("1.5");
    assertThat(status.settings().maxOpenPositions()).isEqualTo(1);
    assertThat(status.settings().minChecklistScore()).isEqualTo(75);
    assertThat(status.meters().maxOpenPositions()).isEqualTo(1);
    assertThat(repository.find(USER).orElseThrow().settings().riskPct())
        .as("the trader's own setting is untouched")
        .isEqualByComparingTo("3");
  }

  @Test
  void asleepTheBreakAfterLossesIsAnHourLonger() {
    sleep().awayUntil(USER, NOW.plus(Duration.ofHours(8)));
    ledger.close("-50", NOW.minus(Duration.ofMinutes(90)));
    ledger.close("-50", NOW.minus(Duration.ofMinutes(70)));

    DisciplineStatus status = engine.evaluate(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.COOLDOWN);
    assertThat(status.until()).isEqualTo(NOW.plus(Duration.ofMinutes(50)));
    assertThat(status.reasons().getFirst()).contains("an hour longer in sleep mode");
  }

  @Test
  void overlayNeverGoesBelowTheSmallestRisk() {
    DisciplineSettings tiny =
        DisciplineSettings.defaults().with(DisciplineSetting.RISK_PCT, new BigDecimal("0.1"));

    assertThat(SleepOverlay.apply(tiny).riskPct()).isEqualByComparingTo("0.1");
  }
}
