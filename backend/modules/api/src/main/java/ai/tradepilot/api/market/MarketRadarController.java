package ai.tradepilot.api.market;

import ai.tradepilot.signal.radar.MarketRadar;
import ai.tradepilot.signal.radar.RadarFrame;
import ai.tradepilot.signal.radar.RadarReading;
import ai.tradepilot.signal.radar.RadarSetup;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The multi-timeframe market radar (R15, ADR-0086): setups the price action reader sees on 1m, 3m
 * and 5m charts of each instrument, each listed once, with any missing context spelled out.
 * Information only. Public, like the other market data under {@code /api/v1/market}: it holds no
 * account data.
 */
@RestController
@RequestMapping("/api/v1/market/radar")
public class MarketRadarController {

  private final MarketRadar radar;

  /**
   * @param radar the market radar
   */
  public MarketRadarController(MarketRadar radar) {
    this.radar = radar;
  }

  /**
   * One reading per configured instrument; empty when the radar is switched off.
   *
   * @return the readings
   */
  @GetMapping
  public List<RadarView> get() {
    return radar.readAll().stream().map(RadarView::from).toList();
  }

  /**
   * One instrument's radar.
   *
   * @param symbol instrument
   * @param at when it was worked out
   * @param frames one per candle size, smallest first
   * @param setups setups seen, each once
   * @param mixed whether the sizes disagree on direction
   * @param complete whether every size had all its context
   */
  public record RadarView(
      String symbol,
      Instant at,
      List<FrameView> frames,
      List<SetupView> setups,
      boolean mixed,
      boolean complete,
      ai.tradepilot.signal.radar.HourRange range) {

    /** Converts a reading. */
    static RadarView from(RadarReading r) {
      return new RadarView(
          r.symbol(),
          r.at(),
          r.frames().stream().map(FrameView::from).toList(),
          r.setups().stream().map(SetupView::from).toList(),
          r.mixed(),
          r.complete(),
          r.range());
    }
  }

  /**
   * One candle size.
   *
   * @param timeframe size code, for example {@code 3m}
   * @param bars closed bars read
   * @param structure market structure in plain words, empty when not readable
   * @param readable whether there were enough bars
   * @param missing plain notes on missing context
   */
  public record FrameView(
      String timeframe, int bars, String structure, boolean readable, List<String> missing) {

    /** Converts a frame. */
    static FrameView from(RadarFrame f) {
      return new FrameView(f.timeframe(), f.bars(), f.structure(), f.readable(), f.missing());
    }
  }

  /**
   * One setup. Prices are decimal strings, like every price the API sends.
   *
   * @param direction LONG or SHORT
   * @param kind setup kind name
   * @param timeframes sizes that show it, smallest first
   * @param stop stop price
   * @param target target price, or null when the path is clear
   * @param reason one plain sentence
   */
  public record SetupView(
      String direction,
      String kind,
      List<String> timeframes,
      String stop,
      String target,
      String reason) {

    /** Converts a setup. */
    static SetupView from(RadarSetup s) {
      return new SetupView(
          s.direction().name(),
          s.kind().name(),
          s.timeframes(),
          plain(s.stop()),
          s.target() > 0 ? plain(s.target()) : null,
          s.reason());
    }

    /** A price without exponent or trailing zeros. */
    private static String plain(double v) {
      return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }
  }
}
