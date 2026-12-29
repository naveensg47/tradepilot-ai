package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.risk.discipline.TradingMood.Effect;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Tests the trading moods and that their preview tells the truth (ADR-0132). */
class TradingMoodTest extends DisciplineFixture {

  private DisciplineSettingsService service;

  @BeforeEach
  void setUp() {
    service =
        new DisciplineSettingsService(engine, repository, DisciplineProperties.defaults(), clock);
  }

  /** The previewed changes by limit. */
  private static Map<DisciplineSetting, Effect> effects(List<TradingMood.Change> changes) {
    return changes.stream()
        .collect(Collectors.toMap(TradingMood.Change::setting, TradingMood.Change::effect));
  }

  @Test
  void aNewAccountIsInNoMood() {
    assertThat(TradingMood.of(DisciplineSettings.defaults())).isEmpty();
  }

  @Test
  void eachStepUpAllowsMore() {
    Function<TradingMood, DisciplineSettings> settings =
        m -> {
          DisciplineSettings s = DisciplineSettings.defaults();
          for (var e : m.limits().entrySet()) {
            s = s.with(e.getKey(), e.getValue());
          }
          return s;
        };
    for (DisciplineSetting s : TradingMood.CALM.limits().keySet()) {
      assertThat(
              s.isTightening(
                  settings.apply(TradingMood.CALM).get(s),
                  settings.apply(TradingMood.BALANCED).get(s)))
          .as("Balanced is not stricter than Calm on %s", s)
          .isFalse();
      assertThat(
              s.isTightening(
                  settings.apply(TradingMood.BALANCED).get(s),
                  settings.apply(TradingMood.BOLD).get(s)))
          .as("Bold is not stricter than Balanced on %s", s)
          .isFalse();
    }
  }

  @Test
  void previewSaysWhatIsNowAndWhatWaits() {
    // Defaults: risk 3%, 4 trades, score 60, good day 2% at half size, brake 5%.
    var changes =
        TradingMood.BALANCED.preview(service.view(USER).settings(), service.view(USER).pending());

    assertThat(effects(changes))
        .isEqualTo(
            Map.of(
                DisciplineSetting.RISK_PCT, Effect.NOW,
                DisciplineSetting.MAX_TRADES_PER_DAY, Effect.AT_RESET,
                DisciplineSetting.GOOD_DAY_PCT, Effect.AT_RESET));
  }

  @Test
  void theValueInForceWithdrawsAWaitingChange() {
    service.update(USER, Map.of(DisciplineSetting.MIN_CHECKLIST_SCORE, new BigDecimal("40")));
    SettingsChangeResult view = service.view(USER);

    var changes = TradingMood.BALANCED.preview(view.settings(), view.pending());

    assertThat(effects(changes))
        .containsEntry(DisciplineSetting.MIN_CHECKLIST_SCORE, Effect.WITHDRAWS_WAITING);
  }

  /** The preview must match what saving does, from a high hand-set risk like Naveen's 30%. */
  @ParameterizedTest
  @EnumSource(TradingMood.class)
  void savingDoesExactlyWhatThePreviewSaid(TradingMood mood) {
    service.view(USER);
    repository.updateSetting(USER, DisciplineSetting.RISK_PCT, new BigDecimal("30"), NOW);
    SettingsChangeResult before = service.view(USER);
    Map<DisciplineSetting, Effect> preview =
        effects(mood.preview(before.settings(), before.pending()));

    SettingsChangeResult after = service.update(USER, mood.limits());

    assertThat(after.tightened())
        .containsExactlyInAnyOrderElementsOf(
            preview.keySet().stream().filter(s -> preview.get(s) == Effect.NOW).toList());
    assertThat(after.pending().stream().map(PendingSettingChange::setting))
        .containsExactlyInAnyOrderElementsOf(
            preview.keySet().stream().filter(s -> preview.get(s) == Effect.AT_RESET).toList());
    assertThat(mood.preview(after.settings(), after.pending())).isEmpty();
    assertThat(TradingMood.of(TradingMood.withPending(after.settings(), after.pending())))
        .contains(mood);
  }

  @Test
  void otherLimitsAreLeftAlone() {
    service.update(USER, Map.of(DisciplineSetting.DAILY_LOSS_PCT, new BigDecimal("2")));

    SettingsChangeResult r = service.update(USER, TradingMood.CALM.limits());

    assertThat(r.settings().dailyLossPct()).isEqualByComparingTo("2");
    assertThat(r.settings().maxOpenPositions()).isEqualTo(2);
  }

  @Test
  void aLimitChangedByHandMakesItYourOwnMix() {
    service.update(USER, TradingMood.CALM.limits());

    SettingsChangeResult r =
        service.update(USER, Map.of(DisciplineSetting.MAX_TRADES_PER_DAY, new BigDecimal("2")));

    assertThat(TradingMood.of(r.settings())).isEmpty();
  }
}
