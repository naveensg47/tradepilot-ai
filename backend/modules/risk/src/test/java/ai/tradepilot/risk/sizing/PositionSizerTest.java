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

  /** ADR-0127: the cut also reaches a trade whose usual size is set by the leverage cap. */
  @Test
  void aSafetyCutHalvesTheContractsEvenWhenLeverageSetTheSize() {
    PositionSizer.CutSize halved = cut("95990", "10000", "0.25");

    assertThat(halved.usual().contracts()).isEqualTo(520);
    assertThat(halved.traded().contracts()).isEqualTo(260);
    assertThat(halved.traded().riskAmount()).isEqualByComparingTo("2.60");
  }

  /** ADR-0127: on a small account the cut stops at one contract instead of blocking the trade. */
  @Test
  void aSafetyCutNeverGoesBelowOneContractOrAddsOne() {
    // 175 x 0.5% = 0.875; 0.5 risk per contract: usually one contract, and the cut keeps it.
    assertThat(cut("95500", "175", "0.125").traded().contracts()).isEqualTo(1);
    // Usually too small to trade: still not traded.
    assertThat(cut("95500", "50", "0.25").traded().contracts()).isZero();
    // No cut: the usual size.
    assertThat(cut("95500", "10000", "0.5").traded().contracts()).isEqualTo(100);
  }

  /** Sizes an entry at 96,000 whose usual risk is 0.5%, cut to the given risk. */
  private PositionSizer.CutSize cut(String stop, String equity, String riskPct) {
    return sizer.sizeWithCut(
        bd("96000"),
        bd(stop),
        bd("0.001"),
        bd(equity),
        bd(riskPct),
        bd("0.5"),
        bd("5"),
        bd(equity),
        null);
  }

  @Test
  void tooWideAStopGivesZeroContracts() {
    PositionSize size =
        sizer.size(bd("96000"), bd("40000"), bd("0.001"), bd("50"), bd("0.5"), bd("5"));

    assertThat(size.contracts()).isZero();
  }

  @Test
  void theLeverageCapUsesOnlyTheFreeMargin() {
    // Risk is still 0.5% of 10,000, but only 2,000 is free next to open trades: 2,000 x 5 / 96.
    PositionSize size =
        sizer.size(
            bd("96000"), bd("95990"), bd("0.001"), bd("10000"), bd("0.5"), bd("5"), bd("2000"));

    assertThat(size.contracts()).isEqualTo(104);
    assertThat(size.cappedByLeverage()).isTrue();
  }

  @Test
  void noFreeMarginGivesZeroContracts() {
    PositionSize size =
        sizer.size(
            bd("96000"), bd("95500"), bd("0.001"), bd("10000"), bd("0.5"), bd("5"), bd("-5"));

    assertThat(size.contracts()).isZero();
  }

  @Test
  void rejectsAStopEqualToTheEntry() {
    assertThatThrownBy(() -> sizer.size(bd("1"), bd("1"), bd("1"), bd("1"), bd("1"), bd("1")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void feesAndSlippageShrinkTheSizeSoALossStaysNearTheBudget() {
    // ADR-0113. 10,000 equity, 0.5% = 50. Stop 500 away plus 125 points of costs = 625 points,
    // 0.625 per contract -> 80 contracts (100 without costs). The reported risk includes costs.
    PositionSize size =
        new PositionSizer()
            .size(
                bd("96000"),
                bd("95500"),
                bd("0.001"),
                bd("10000"),
                bd("0.5"),
                bd("5"),
                bd("10000"),
                bd("125"));

    assertThat(size.contracts()).isEqualTo(80);
    assertThat(size.riskAmount()).isEqualByComparingTo("50.00");
  }

  @Test
  void negativeCostsAreRefused() {
    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            new PositionSizer()
                .size(
                    bd("96000"),
                    bd("95500"),
                    bd("0.001"),
                    bd("10000"),
                    bd("0.5"),
                    bd("5"),
                    bd("10000"),
                    bd("-1")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static BigDecimal bd(String value) {
    return new BigDecimal(value);
  }
}
