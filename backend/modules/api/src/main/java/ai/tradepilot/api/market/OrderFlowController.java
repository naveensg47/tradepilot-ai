package ai.tradepilot.api.market;

import ai.tradepilot.marketdata.orderflow.OrderFlowMeter;
import ai.tradepilot.marketdata.orderflow.OrderFlowReading;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The buyers vs sellers meter (ADR-0079): who is pushing each instrument right now, from the real
 * market's last few minutes of trading. The page polls it every few seconds. Public, like the other
 * market data under {@code /api/v1/market}: it holds no account data.
 */
@RestController
@RequestMapping("/api/v1/market/order-flow")
public class OrderFlowController {

  private final OrderFlowMeter meter;

  /**
   * @param meter the buyers vs sellers meter
   */
  public OrderFlowController(OrderFlowMeter meter) {
    this.meter = meter;
  }

  /**
   * One reading per instrument the meter reads; an instrument whose tape has not been read yet is
   * left out.
   *
   * @return the readings
   */
  @GetMapping
  public List<OrderFlowView> get() {
    return meter.settings().symbols().stream()
        .flatMap(symbol -> meter.reading(symbol).stream())
        .map(OrderFlowView::from)
        .toList();
  }

  /**
   * One instrument's meter. Volumes are decimal strings, like every price the API sends.
   *
   * @param symbol instrument
   * @param buyPercent buyers' share of the volume, 0 to 100
   * @param sellPercent sellers' share of the volume, 0 to 100
   * @param buyVolume contracts bought by takers
   * @param sellVolume contracts sold by takers
   * @param trades trades counted
   * @param windowSeconds how far back it counts
   * @param control BUYERS, SELLERS, BALANCED or TOO_QUIET
   * @param controlPercent the share at which a side is in control
   * @param at when it was worked out
   */
  public record OrderFlowView(
      String symbol,
      int buyPercent,
      int sellPercent,
      String buyVolume,
      String sellVolume,
      int trades,
      long windowSeconds,
      String control,
      int controlPercent,
      Instant at) {

    /** Converts a reading. */
    static OrderFlowView from(OrderFlowReading r) {
      return new OrderFlowView(
          r.symbol(),
          r.buyPercent(),
          r.sellPercent(),
          plain(r.buyVolume()),
          plain(r.sellVolume()),
          r.trades(),
          r.window().toSeconds(),
          r.control().name(),
          r.controlPercent(),
          r.at());
    }

    /** A decimal without exponent or trailing zeros. */
    private static String plain(BigDecimal v) {
      return v.stripTrailingZeros().toPlainString();
    }
  }
}
