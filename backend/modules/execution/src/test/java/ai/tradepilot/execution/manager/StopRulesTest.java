package ai.tradepilot.execution.manager;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link StopRules}: both directions, tick rounding and the one-way rule. */
class StopRulesTest {

  private static final BigDecimal TICK = new BigDecimal("0.5");

  @Test
  void breakEvenSitsJustPastTheEntryOnTheProfitSide() {
    assertThat(StopRules.breakEven(Direction.LONG, bd("96000"), bd("0.1"), TICK))
        .isEqualByComparingTo("96096");
    assertThat(StopRules.breakEven(Direction.SHORT, bd("96000"), bd("0.1"), TICK))
        .isEqualByComparingTo("95904");
    // 2650.3 x 1.001 = 2652.9503 -> next tick up for a long.
    assertThat(StopRules.breakEven(Direction.LONG, bd("2650.3"), bd("0.1"), new BigDecimal("0.01")))
        .isEqualByComparingTo("2652.96");
  }

  @Test
  void trailingHangsAtrsBehindTheBestPriceRoundedLoose() {
    assertThat(StopRules.trailing(Direction.LONG, bd("98000.2"), bd("400"), bd("2"), TICK))
        .isEqualByComparingTo("97200");
    assertThat(StopRules.trailing(Direction.SHORT, bd("94000.2"), bd("400"), bd("2"), TICK))
        .isEqualByComparingTo("94800.5");
  }

  @Test
  void aStopOnlyEverTightens() {
    assertThat(StopRules.tightens(Direction.LONG, bd("95000"), bd("95000.5"), TICK)).isTrue();
    assertThat(StopRules.tightens(Direction.LONG, bd("95000"), bd("95000.2"), TICK)).isFalse();
    assertThat(StopRules.tightens(Direction.LONG, bd("95000"), bd("94000"), TICK)).isFalse();
    assertThat(StopRules.tightens(Direction.SHORT, bd("97000"), bd("96000"), TICK)).isTrue();
    assertThat(StopRules.tightens(Direction.SHORT, bd("97000"), bd("97500"), TICK)).isFalse();
  }

  @Test
  void aStopTooCloseToThePriceIsNotSafe() {
    assertThat(StopRules.safeDistance(Direction.LONG, bd("97000"), bd("96000"), bd("100")))
        .isTrue();
    assertThat(StopRules.safeDistance(Direction.LONG, bd("96050"), bd("96000"), bd("100")))
        .isFalse();
    assertThat(StopRules.safeDistance(Direction.SHORT, bd("95000"), bd("96000"), bd("100")))
        .isTrue();
  }

  @Test
  void reachedAndBetterWorkBothWays() {
    assertThat(StopRules.reached(Direction.LONG, bd("97000"), bd("97000"))).isTrue();
    assertThat(StopRules.reached(Direction.SHORT, bd("95100"), bd("95000"))).isFalse();
    assertThat(StopRules.better(Direction.SHORT, bd("95100"), bd("95000")))
        .isEqualByComparingTo("95000");
  }

  private static BigDecimal bd(String v) {
    return new BigDecimal(v);
  }
}
