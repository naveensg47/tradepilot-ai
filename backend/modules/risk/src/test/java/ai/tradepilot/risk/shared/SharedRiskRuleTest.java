package ai.tradepilot.risk.shared;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.discipline.TradeLedger.OpenTrade;
import java.math.BigDecimal;
import java.util.List;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

/** The shared risk cap (ADR-0061) with 1% per trade, so a bet may risk 1.5% in all. */
class SharedRiskRuleTest {

  private static final BigDecimal ONE = BigDecimal.ONE;
  private static final SharedRiskSettings SETTINGS = SharedRiskSettings.defaults();

  @Test
  void sameWayOnLinkedMarketsIsSizedDownToWhatIsLeft() {
    SharedRiskRule.Result r =
        SharedRiskRule.apply(
            "XAUTUSD",
            Direction.LONG,
            ONE,
            ONE,
            List.of(new OpenTrade("BTCUSD", Direction.LONG, ONE)),
            corr(0.7),
            SETTINGS);

    assertThat(r.riskPct()).isEqualByComparingTo("0.5");
    assertThat(r.why()).contains("BTCUSD LONG").contains("moves together").contains("0.5%");
  }

  @Test
  void oppositeSidesOnMarketsMovingAgainstEachOtherAreOneBetToo() {
    SharedRiskRule.Result r =
        SharedRiskRule.apply(
            "XAUTUSD",
            Direction.SHORT,
            ONE,
            ONE,
            List.of(new OpenTrade("BTCUSD", Direction.LONG, ONE)),
            corr(-0.6),
            SETTINGS);

    assertThat(r.riskPct()).isEqualByComparingTo("0.5");
  }

  @Test
  void hedgeIsNotTouched() {
    SharedRiskRule.Result r =
        SharedRiskRule.apply(
            "XAUTUSD",
            Direction.SHORT,
            ONE,
            ONE,
            List.of(new OpenTrade("BTCUSD", Direction.LONG, ONE)),
            corr(0.8),
            SETTINGS);

    assertThat(r.applied()).isFalse();
    assertThat(r.riskPct()).isEqualByComparingTo("1");
  }

  @Test
  void unrelatedMarketsAreNotTouched() {
    SharedRiskRule.Result r =
        SharedRiskRule.apply(
            "XAUTUSD",
            Direction.LONG,
            ONE,
            ONE,
            List.of(new OpenTrade("BTCUSD", Direction.LONG, ONE)),
            corr(0.3),
            SETTINGS);

    assertThat(r.applied()).isFalse();
  }

  @Test
  void nothingLeftGivesZero() {
    SharedRiskRule.Result r =
        SharedRiskRule.apply(
            "XAUTUSD",
            Direction.LONG,
            ONE,
            ONE,
            List.of(new OpenTrade("BTCUSD", Direction.LONG, new BigDecimal("1.5"))),
            corr(0.9),
            SETTINGS);

    assertThat(r.riskPct().signum()).isZero();
    assertThat(r.applied()).isTrue();
  }

  /** A fixed correlation between any two markets. */
  private static Comovement corr(double c) {
    return (a, b) -> OptionalDouble.of(c);
  }
}
