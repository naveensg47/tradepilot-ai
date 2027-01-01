package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.style.TradeTypes;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The AI's plan is checked on the chart of the trade type it picked (ADR-0114). Bitcoin: 5 minute
 * candles about 150 points (scalp stop 112-375), hourly about 600 (swing stop 600-1800).
 */
class TypedPlanCheckTest {

  private static final Instant NOW = Instant.parse("2026-12-21T14:30:00Z");
  private static final BigDecimal ENTRY = new BigDecimal("96000");
  private static final TradingStyleSettings STYLES = TradingStyleSettings.defaultSettings();

  private final TradeTypes types = mock(TradeTypes.class);
  private final SignalSettings settings = SignalSettings.defaults();
  private final TypedPlanCheck check =
      new TypedPlanCheck(
          new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer()),
          new AiLedRead(AiLedSettings.defaults(), () -> null),
          types);

  @BeforeEach
  void setUp() {
    TradeTypes.Limits scalp =
        new TradeTypes.Limits(
            TradingStyle.SCALP, STYLES.profile(TradingStyle.SCALP), Timeframe.M5, 150);
    TradeTypes.Limits swing =
        new TradeTypes.Limits(
            TradingStyle.SWING, STYLES.profile(TradingStyle.SWING), Timeframe.H1, 600);
    when(types.forChoice(eq("BTCUSD"), eq(TradingStyle.SWING), any(), any(), anyDouble()))
        .thenReturn(swing);
    when(types.forChoice(eq("BTCUSD"), eq(TradingStyle.SCALP), any(), any(), anyDouble()))
        .thenReturn(scalp);
  }

  @Test
  void aSwingWithAStopBeyondAnHourlyLevelIsAcceptedAndRemembersItsType() {
    Evaluation e = check(TradingStyle.SWING);

    assertThat(e).isInstanceOf(Evaluation.Accepted.class);
    var signal = ((Evaluation.Accepted) e).signal();
    assertThat(signal.levels().stop()).isEqualByComparingTo("95100");
    assertThat(signal.horizon().style()).isEqualTo(TradingStyle.SWING);
    assertThat(signal.horizon().timeframe()).isEqualTo(Timeframe.H1);
    assertThat(signal.horizon().atr()).isEqualByComparingTo("600");
  }

  @Test
  void theSamePlanAsAScalpIsTooWide() {
    Evaluation e = check(TradingStyle.SCALP);

    assertThat(e)
        .isInstanceOfSatisfying(
            Evaluation.Rejected.class, r -> assertThat(r.detail()).contains("900 points away"));
  }

  @Test
  void codesOwnScalpIsNotTradedWhereScalpsAreOff() {
    Evaluation accepted = check(TradingStyle.SWING);
    when(types.codePlanClosed("BTCUSD")).thenReturn(Optional.of("Scalp trades are off"));

    assertThat(check.finishCodePlan(accepted, "BTCUSD", NOW, Timeframe.M5, 150))
        .isInstanceOfSatisfying(
            Evaluation.Rejected.class,
            r -> assertThat(r.detail()).contains("Scalp trades are off"));
  }

  /** A long with a 900-point stop, TP1 800 points and TP3 1600 points away. */
  private Evaluation check(TradingStyle type) {
    SetupJudgement judgement =
        new SetupJudgement(
            true,
            Direction.LONG,
            SetupType.BREAK_RETEST,
            4,
            "Back under 95,200",
            "Hourly break and retest of 95,500.",
            List.of(),
            null,
            new AiTradePlan(95100, 96800, 97200, 97600, type));
    return check.check(judgement, ENTRY, Fixtures.BTC, NOW, Timeframe.M5, 150);
  }
}
