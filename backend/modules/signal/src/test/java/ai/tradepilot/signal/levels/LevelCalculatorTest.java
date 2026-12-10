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
  void pointTargetsSitAtOneOneAndAHalfAndTwoTimesThePoints() {
    // Scalp, 200 points. Stop below the swing low 95,500 by 0.25 ATR: 95,400 (600 risk).
    TradeLevels levels =
        calculator.calculate(
            Direction.LONG, bd("96000"), Fixtures.snapshot(98000), TICK, bd("200"));

    assertThat(levels.stop()).isEqualByComparingTo("95400");
    assertThat(levels.target1()).isEqualByComparingTo("96200");
    assertThat(levels.target2()).isEqualByComparingTo("96300");
    assertThat(levels.target3()).isEqualByComparingTo("96400");
    // 200 reward for 600 risk.
    assertThat(levels.rewardToRisk()).isEqualByComparingTo("0.33");
  }

  @Test
  void pointTargetsDoNotSqueezeAWideStructuralStop() {
    // Swing high far away: with R targets it is clamped to 3 ATR; with points it stays honest.
    TradeLevels levels =
        calculator.calculate(
            Direction.SHORT, bd("96000"), Fixtures.snapshot(99000), TICK, bd("200"));

    assertThat(levels.stop()).isEqualByComparingTo("99100");
  }

  @Test
  void tightSwingLowGivesAScalpWorthTaking() {
    // Swing low 95,900, ATR 400, buffer 100: the stop goes 200 below (above the 0.4 ATR minimum),
    // so a 200-point target pays 1R.
    var tight =
        new LevelCalculator(
            new ai.tradepilot.signal.SignalSettings(
                3,
                new BigDecimal("1.0"),
                new BigDecimal("3.0"),
                new BigDecimal("0.25"),
                new BigDecimal("0.4"),
                new BigDecimal("3.0"),
                new BigDecimal("0.5"),
                new BigDecimal("10000"),
                new BigDecimal("0.5"),
                new BigDecimal("5"),
                2500,
                24));
    TradeLevels levels =
        tight.calculate(
            Direction.LONG, bd("96000"), Fixtures.snapshot(98000, 95900), TICK, bd("200"));

    assertThat(levels.stop()).isEqualByComparingTo("95800");
    assertThat(levels.rewardToRisk()).isEqualByComparingTo("1.00");
  }

  @Test
  void aNearBarrierCutsThePointReward() {
    // Resistance 96,250 is 250 above (more than 0.5 ATR): reward is min(250, 400) = 250.
    TradeLevels levels =
        calculator.calculate(
            Direction.LONG, bd("96000"), Fixtures.snapshot(96250), TICK, bd("400"));

    assertThat(levels.opposingLevel()).isEqualByComparingTo("96250");
    assertThat(levels.rewardToRisk()).isEqualByComparingTo("0.41");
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
