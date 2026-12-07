package ai.tradepilot.signal.levels;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.junit.jupiter.api.Test;

/** Unit tests for code-computed levels. */
class LevelCalculatorTest {

  private static final BigDecimal TICK = new BigDecimal("0.5");
  private final LevelCalculator calculator = new LevelCalculator(SignalSettings.defaults());

  @Test
  void longStopSitsBelowTheSwingLowWithABuffer() {
    // Swing low 95,500 - 0.25 ATR (100) = 95,400: 600 below entry = 1.5 ATR, inside 1-3 ATR.
    TradeLevels levels =
        calculator.calculate(Direction.LONG, bd("96000"), Fixtures.snapshot(98000), TICK);

    assertThat(levels.stop()).isEqualByComparingTo("95400");
    assertThat(levels.riskPerUnit()).isEqualByComparingTo("600");
    assertThat(levels.target1()).isEqualByComparingTo("96600");
    assertThat(levels.target2()).isEqualByComparingTo("97200");
    assertThat(levels.target3()).isEqualByComparingTo("97800");
    // Room to the swing high: 2,000 / 600 = 3.33, capped at 3.
    assertThat(levels.rewardToRisk()).isEqualByComparingTo("3.0");
    assertThat(levels.opposingLevel()).isEqualByComparingTo("98000");
  }

  @Test
  void rewardToRiskUsesTheRoomToResistance() {
    TradeLevels levels =
        calculator.calculate(Direction.LONG, bd("96000"), Fixtures.snapshot(96600), TICK);

    assertThat(levels.rewardToRisk()).isEqualByComparingTo("1.00");
  }

  @Test
  void freshHighCountsAsOpenRoom() {
    TradeLevels levels =
        calculator.calculate(Direction.LONG, bd("96000"), Fixtures.snapshot(96100), TICK);

    assertThat(levels.rewardToRisk()).isEqualByComparingTo("3.0");
    assertThat(levels.opposingLevel()).isNull();
  }

  @Test
  void shortStopIsClampedToThreeAtr() {
    // Swing high far away (99,000 + 100 buffer = 3,100 above) is clamped to 3 ATR = 1,200.
    TradeLevels levels =
        calculator.calculate(Direction.SHORT, bd("96000"), Fixtures.snapshot(99000), TICK);

    assertThat(levels.stop()).isEqualByComparingTo("97200");
    assertThat(levels.target1()).isEqualByComparingTo("94800");
    assertThat(levels.target1()).isLessThan(levels.entry());
  }

  @Test
  void roundsStopAwayFromEntryOnTheTickGrid() {
    assertThat(LevelCalculator.roundToTick(bd("95400.3"), TICK, RoundingMode.FLOOR))
        .isEqualByComparingTo("95400");
    assertThat(LevelCalculator.roundToTick(bd("95400.3"), TICK, RoundingMode.CEILING))
        .isEqualByComparingTo("95400.5");
  }

  private static BigDecimal bd(String value) {
    return new BigDecimal(value);
  }
}
