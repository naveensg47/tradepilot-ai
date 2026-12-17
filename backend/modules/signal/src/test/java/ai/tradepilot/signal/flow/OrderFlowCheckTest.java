package ai.tradepilot.signal.flow;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.common.domain.TakerTrade.Side;
import ai.tradepilot.marketdata.orderflow.OrderFlowMeter;
import ai.tradepilot.marketdata.orderflow.OrderFlowSettings;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SkipReason;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Only the other side clearly in control stops an entry; anything else lets it through. */
class OrderFlowCheckTest {

  private static final Instant NOW = Instant.parse("2026-12-17T09:00:00Z");

  private final OrderFlowMeter meter =
      new OrderFlowMeter(
          OrderFlowSettings.defaults(), symbol -> List.of(), Clock.fixed(NOW, ZoneOffset.UTC));
  private final OrderFlowCheck check = new OrderFlowCheck(new OrderFlowCheckSettings(true), meter);

  private void tape(int buys, int sells) {
    List<TakerTrade> trades = new ArrayList<>();
    for (int i = 0; i < buys + sells; i++) {
      trades.add(
          new TakerTrade(
              "XAUTUSD",
              new BigDecimal("2650"),
              BigDecimal.TEN,
              i < buys ? Side.BUY : Side.SELL,
              NOW.minusSeconds(i)));
    }
    meter.record("XAUTUSD", trades);
  }

  @Test
  void aBuyWaitsWhileSellersAreInControl() {
    tape(5, 25);

    assertThat(check.against("XAUTUSD", Direction.LONG))
        .get()
        .asString()
        .startsWith("Sellers are in control (")
        .endsWith("a buy waits until buyers step back in.");
    assertThat(check.against("XAUTUSD", Direction.SHORT)).isEmpty();
  }

  @Test
  void balancedQuietOrUnknownFlowLetsTradesThrough() {
    assertThat(check.against("XAUTUSD", Direction.LONG)).as("no reading yet").isEmpty();
    tape(15, 15);
    assertThat(check.against("XAUTUSD", Direction.LONG)).isEmpty();
    assertThat(check.against("XAUTUSD", Direction.SHORT)).isEmpty();
    assertThat(OrderFlowCheck.off().against("XAUTUSD", Direction.LONG)).isEmpty();
  }

  @Test
  void rejectionsKeepTheirReasonAndOnlyAcceptedPlansAreChecked() {
    Evaluation rejected = new Evaluation.Rejected(SkipReason.NO_SETUP, "nothing");
    tape(25, 5);

    assertThat(check.apply("XAUTUSD", rejected)).isSameAs(rejected);
    assertThat(check.describe("XAUTUSD"))
        .startsWith("- buyers vs sellers (real-market trades): Buyers ")
        .endsWith("buyers in control\n");
  }
}
