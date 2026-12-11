package ai.tradepilot.backtest.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.execution.manager.TradeManagerSettings;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.signal.SignalSettings;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class StrategyConfigTest {

  private final StrategyConfig live =
      StrategyConfig.of(
          "setup-judge-v2",
          SignalSettings.defaults(),
          TradeManagerSettings.defaults(),
          DisciplineSettings.defaults(),
          "INTRADAY",
          null);

  @Test
  void equalRulesHaveEqualFingerprintsWhateverTheNumberScale() {
    StrategyConfig same = live.with(overrides(new BigDecimal("3.00"), null));

    assertThat(same.fingerprint()).isEqualTo(live.fingerprint()).hasSize(16);
  }

  @Test
  void anyChangedRuleChangesTheFingerprint() {
    assertThat(live.with(overrides(null, new BigDecimal("3"))).fingerprint())
        .isNotEqualTo(live.fingerprint());
    assertThat(live.with(overrides(new BigDecimal("0.25"), null)).fingerprint())
        .isNotEqualTo(live.fingerprint());
  }

  @Test
  void overridesKeepEverythingTheyDoNotName() {
    StrategyConfig changed = live.with(overrides(null, new BigDecimal("3")));

    assertThat(changed.trailAtrMultiple()).isEqualByComparingTo("3");
    assertThat(changed.riskPct()).isEqualByComparingTo(live.riskPct());
    assertThat(changed.managerSettings().trailAtrMultiple()).isEqualByComparingTo("3");
    assertThat(live.with(null)).isSameAs(live);
  }

  @Test
  void valuesNoLiveSettingCouldHoldAreRefused() {
    assertThatThrownBy(() -> live.with(overrides(new BigDecimal("60"), null)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> live.with(overrides(null, new BigDecimal("0.1"))))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** Changes risk and trailing distance only. */
  private static StrategyOverrides overrides(BigDecimal riskPct, BigDecimal trail) {
    return new StrategyOverrides(riskPct, null, null, trail, null, null, null);
  }
}
