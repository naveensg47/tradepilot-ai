package ai.tradepilot.signal.rangetrial;

import static ai.tradepilot.signal.rangetrial.QuarterCandles.INDICATORS;
import static ai.tradepilot.signal.rangetrial.QuarterCandles.candle;
import static ai.tradepilot.signal.rangetrial.QuarterCandles.endingAt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link RangeTrialRule}: a range from 900 to 1100. */
class RangeTrialRuleTest {

  private static final BigDecimal TICK = new BigDecimal("0.5");

  @Test
  void buysAStretchDownInTheLowerHalf() {
    RangeTrialRule.Plan plan = read(endingAt(950, 935)).plan();

    assertThat(plan.direction()).isEqualTo(Direction.LONG);
    assertThat(plan.stop()).isEqualByComparingTo("850"); // a quarter of the 200 below 900
    assertThat(plan.target()).isEqualByComparingTo("1060"); // 80% of the way across
  }

  @Test
  void sellsAStretchUpInTheUpperHalf() {
    RangeTrialRule.Plan plan = read(endingAt(1050, 1065)).plan();

    assertThat(plan.direction()).isEqualTo(Direction.SHORT);
    assertThat(plan.stop()).isEqualByComparingTo("1150");
    assertThat(plan.target()).isEqualByComparingTo("940");
  }

  @Test
  void waitsInsideTheBandsAndOnTheWrongHalf() {
    assertThat(read(endingAt(950, 950)).plan()).isNull();
    assertThat(read(endingAt(1050, 1035)).plan()).as("down, but still in the upper half").isNull();
  }

  @Test
  void aCloseOutsideTheRangeIsABreakoutAndNotATurn() {
    RangeTrialRule.Reading reading = read(endingAt(950, 899));
    assertThat(reading.sideways()).isTrue();
    assertThat(reading.plan()).isNull();
  }

  @Test
  void aTrendIsNotSideways() {
    List<Candle> climb = new ArrayList<>();
    for (int i = 0; i < RangeTrialRule.CANDLES; i++) {
      climb.add(candle(i, 1000 + i, 1002 + i, 999 + i, 1001 + i));
    }
    assertThat(read(climb).sideways()).isFalse();
  }

  @Test
  void refusesTooFewCandles() {
    List<Candle> few = endingAt(950, 935).subList(0, RangeTrialRule.RANGE_CANDLES);
    assertThatThrownBy(() -> read(few)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void levelsAreRoundedToTheTick() {
    TradeLevels levels =
        RangeTrialRule.levels(
                new RangeTrialRule.Plan(
                    Direction.LONG, new BigDecimal("850.3"), new BigDecimal("1060.1")),
                new BigDecimal("935"),
                TICK)
            .orElseThrow();
    assertThat(levels.stop()).isEqualByComparingTo("850.5");
    assertThat(levels.target1()).isEqualByComparingTo("1060");
    assertThat(levels.target3()).isEqualByComparingTo("1060");
    assertThat(levels.riskPerUnit()).isEqualByComparingTo("84.5");
  }

  @Test
  void aRangeOfNothingIsNotTraded() {
    BigDecimal same = new BigDecimal("935");
    assertThat(
            RangeTrialRule.levels(new RangeTrialRule.Plan(Direction.LONG, same, same), same, TICK))
        .isEmpty();
  }

  /** Reads the newest candle. */
  private static RangeTrialRule.Reading read(List<Candle> candles) {
    return RangeTrialRule.read(INDICATORS.calculate(candles));
  }
}
