package ai.tradepilot.marketdata.orderflow;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Buyers vs sellers meter settings, bound from {@code tradepilot.marketdata.order-flow.*}
 * (ADR-0079).
 *
 * @param enabled {@code true} reads the tape
 * @param symbols instruments it reads
 * @param window how far back the meter counts
 * @param pollEvery how often the tape is read; Delta returns about the last 50 trades, which is 7
 *     to 15 seconds of trading, so a few seconds loses nothing that matters
 * @param controlPercent a side is in control at this share of the volume or more
 * @param minTrades fewer trades than this in the window is too little to call
 */
@ConfigurationProperties("tradepilot.marketdata.order-flow")
public record OrderFlowSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"XAUTUSD", "BTCUSD"}) List<String> symbols,
    @DefaultValue("3m") Duration window,
    @DefaultValue("3s") Duration pollEvery,
    @DefaultValue("60") int controlPercent,
    @DefaultValue("20") int minTrades) {

  /** Copies the list and checks the numbers. */
  public OrderFlowSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    window = window == null ? Duration.ofMinutes(3) : window;
    pollEvery = pollEvery == null ? Duration.ofSeconds(3) : pollEvery;
    if (window.toSeconds() < 30) {
      throw new IllegalArgumentException("order-flow window must be at least 30 seconds");
    }
    if (controlPercent <= 50 || controlPercent > 100) {
      throw new IllegalArgumentException("order-flow control-percent must be 51 to 100");
    }
    if (minTrades < 1) {
      throw new IllegalArgumentException("order-flow min-trades must be at least 1");
    }
  }

  /**
   * The defaults, for tests: gold and Bitcoin, 3 minutes, 60% is in control, 20 trades minimum.
   *
   * @return the default settings
   */
  public static OrderFlowSettings defaults() {
    return new OrderFlowSettings(
        true, List.of("XAUTUSD", "BTCUSD"), Duration.ofMinutes(3), Duration.ofSeconds(3), 60, 20);
  }
}
