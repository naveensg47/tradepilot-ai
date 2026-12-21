package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests the drawdown brake walk (ADR-0110) on its own, without the engine. */
class DrawdownBrakeTest {

  private static final BigDecimal FIVE = new BigDecimal("5");

  /** Profits in close order. */
  private static List<BigDecimal> pnls(String... values) {
    return Arrays.stream(values).map(BigDecimal::new).toList();
  }

  @Test
  void aSmallFallDoesNotBrake() {
    // Start 10,000, up to 10,400, down to 10,000: 3.85% below the best.
    var d = DrawdownBrake.evaluate(pnls("400", "-400"), new BigDecimal("10000"), FIVE);

    assertThat(d.on()).isTrue();
    assertThat(d.recovering()).isFalse();
    assertThat(d.peak()).isEqualByComparingTo("10400");
    assertThat(d.fallPct()).isEqualByComparingTo("3.85");
  }

  @Test
  void aFallOfTheShareStartsRecoveryAndSaysWhereItEnds() {
    // 10,000 -> 10,400 peak -> 9,880 (5% below) -> 9,600 low.
    var d = DrawdownBrake.evaluate(pnls("400", "-520", "-280"), new BigDecimal("9600"), FIVE);

    assertThat(d.recovering()).isTrue();
    assertThat(d.low()).isEqualByComparingTo("9600");
    // Halfway from 9,600 back to 10,400.
    assertThat(d.recoverAt()).isEqualByComparingTo("10000");
  }

  @Test
  void winningBackHalfEndsRecoveryAndTheNewPeakStartsThere() {
    // Low 9,600, back to 10,000 ends it; a later dip to 9,700 is only 3% from the new peak.
    var d =
        DrawdownBrake.evaluate(
            pnls("400", "-520", "-280", "250", "150", "-300"), new BigDecimal("9700"), FIVE);

    assertThat(d.recovering()).isFalse();
    assertThat(d.peak()).isEqualByComparingTo("10000");
    assertThat(d.fallPct()).isEqualByComparingTo("3.00");
  }

  @Test
  void stillRecoveringBeforeHalfIsWonBack() {
    var d =
        DrawdownBrake.evaluate(pnls("400", "-520", "-280", "300"), new BigDecimal("9900"), FIVE);

    assertThat(d.recovering()).isTrue();
    assertThat(d.recoverAt()).isEqualByComparingTo("10000");
  }

  @Test
  void aDepositDoesNotEndRecovery() {
    // Same trades as above, but 5,000 was paid in: every balance moves up together.
    var d = DrawdownBrake.evaluate(pnls("400", "-520", "-280"), new BigDecimal("14600"), FIVE);

    assertThat(d.recovering()).isTrue();
    assertThat(d.recoverAt()).isEqualByComparingTo("15000");
  }

  @Test
  void zeroIsOff() {
    var d = DrawdownBrake.evaluate(pnls("-5000"), new BigDecimal("5000"), BigDecimal.ZERO);

    assertThat(d.on()).isFalse();
    assertThat(d.recovering()).isFalse();
  }
}
