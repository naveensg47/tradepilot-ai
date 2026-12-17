package ai.tradepilot.marketdata.orderflow;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.common.domain.TakerTrade.Side;
import ai.tradepilot.marketdata.orderflow.OrderFlowReading.Control;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Shares, control, the window, and that a trade seen in two polls counts once. */
class OrderFlowMeterTest {

  private static final Instant NOW = Instant.parse("2026-12-17T09:00:00Z");

  private final MutableClock clock = new MutableClock(NOW);
  private final OrderFlowMeter meter =
      new OrderFlowMeter(OrderFlowSettings.defaults(), symbol -> List.of(), clock);

  private static TakerTrade trade(Side side, String size, int secondsAgo) {
    return new TakerTrade(
        "BTCUSD",
        new BigDecimal("44745"),
        new BigDecimal(size),
        side,
        NOW.minusSeconds(secondsAgo));
  }

  private static List<TakerTrade> mix(int buys, int sells) {
    List<TakerTrade> trades = new ArrayList<>();
    for (int i = 0; i < buys; i++) {
      trades.add(trade(Side.BUY, String.valueOf(10 + i), i));
    }
    for (int i = 0; i < sells; i++) {
      trades.add(trade(Side.SELL, String.valueOf(10 + i), i));
    }
    return trades;
  }

  @Test
  void buyersWithMostOfTheVolumeAreInControl() {
    meter.record("BTCUSD", mix(20, 8));

    OrderFlowReading r = meter.reading("BTCUSD").orElseThrow();

    assertThat(r.buyPercent() + r.sellPercent()).isEqualTo(100);
    assertThat(r.buyPercent()).isGreaterThanOrEqualTo(60);
    assertThat(r.control()).isEqualTo(Control.BUYERS);
    assertThat(r.trades()).isEqualTo(28);
    assertThat(r.describe())
        .startsWith("Buyers ")
        .contains("last 3 minutes")
        .endsWith("buyers in control");
  }

  @Test
  void anEvenTapeIsBalancedAndAThinOneTooQuiet() {
    meter.record("BTCUSD", mix(15, 15));
    assertThat(meter.reading("BTCUSD").orElseThrow().control()).isEqualTo(Control.BALANCED);

    OrderFlowMeter fresh =
        new OrderFlowMeter(OrderFlowSettings.defaults(), symbol -> List.of(), clock);
    fresh.record("BTCUSD", mix(10, 0));
    assertThat(fresh.reading("BTCUSD").orElseThrow().control()).isEqualTo(Control.TOO_QUIET);
  }

  @Test
  void aTradeSeenInTwoPollsCountsOnceButTwinTradesCountTwice() {
    List<TakerTrade> poll = new ArrayList<>(mix(20, 0));
    poll.add(trade(Side.SELL, "5", 1));
    poll.add(trade(Side.SELL, "5", 1));
    meter.record("BTCUSD", poll);
    meter.record("BTCUSD", poll);

    assertThat(meter.reading("BTCUSD").orElseThrow().trades()).isEqualTo(22);
  }

  @Test
  void tradesOlderThanTheWindowDropOut() {
    meter.record("BTCUSD", mix(25, 0));
    clock.now = NOW.plusSeconds(200);

    assertThat(meter.reading("BTCUSD").orElseThrow().trades()).isZero();
    assertThat(meter.reading("ETHUSD")).isEmpty();
  }

  /** A clock the test can move. */
  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
