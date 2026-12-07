package ai.tradepilot.risk.sizing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Unit tests for fixed-fractional sizing. */
class PositionSizerTest {

  private final PositionSizer sizer = new PositionSizer();

  @Test
  void risksTheBudgetAndRoundsDown() {
    // 10,000 equity, 0.5% risk = 50. Stop 500 away, 0.001 BTC per contract = 0.5 per contract.
    PositionSize size =
        sizer.size(bd("96000"), bd("95500"), bd("0.001"), bd("10000"), bd("0.5"), bd("5"));

    assertThat(size.contracts()).isEqualTo(100);
    assertThat(size.riskAmount()).isEqualByComparingTo("50");
    assertThat(size.notional()).isEqualByComparingTo("9600");
    assertThat(size.leverage()).isEqualByComparingTo("0.96");
    assertThat(size.cappedByLeverage()).isFalse();
  }

  @Test
  void leverageCapWinsWhenTheStopIsVeryTight() {
    // Stop 10 away: the risk budget alone would allow 5,000 contracts (480,000 notional).
    PositionSize size =
        sizer.size(bd("96000"), bd("95990"), bd("0.001"), bd("10000"), bd("0.5"), bd("5"));

    assertThat(size.contracts()).isEqualTo(520);
    assertThat(size.cappedByLeverage()).isTrue();
    assertThat(size.leverage()).isLessThanOrEqualTo(bd("5"));
  }

  @Test
  void tooWideAStopGivesZeroContracts() {
    PositionSize size =
        sizer.size(bd("96000"), bd("40000"), bd("0.001"), bd("50"), bd("0.5"), bd("5"));

    assertThat(size.contracts()).isZero();
  }

  @Test
  void rejectsAStopEqualToTheEntry() {
    assertThatThrownBy(() -> sizer.size(bd("1"), bd("1"), bd("1"), bd("1"), bd("1"), bd("1")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static BigDecimal bd(String value) {
    return new BigDecimal(value);
  }
}
