package ai.tradepilot.signal.afternews;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * After-the-news settings, bound from {@code tradepilot.signal.after-news.*} (ADR-0078).
 *
 * @param enabled {@code true} turns the setup on
 * @param symbols instruments it watches
 * @param windowMinutes setups are taken for this many minutes after the release
 * @param baselineCandles the spike is compared with the average range of this many 5 minute candles
 *     before the release
 * @param minSpikeRatio the spike's range must be at least this many average ranges, else the news
 *     did not move the market and there is nothing to trade
 * @param buffer a close must be this share of the spike's range beyond the level; stops sit the
 *     same distance beyond theirs
 * @param minBodyShare a follow-through or reversal candle's body is at least this share of its
 *     range
 */
@ConfigurationProperties("tradepilot.signal.after-news")
public record AfterNewsSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"XAUTUSD", "BTCUSD"}) List<String> symbols,
    @DefaultValue("60") int windowMinutes,
    @DefaultValue("12") int baselineCandles,
    @DefaultValue("1.5") BigDecimal minSpikeRatio,
    @DefaultValue("0.1") BigDecimal buffer,
    @DefaultValue("0.5") BigDecimal minBodyShare) {

  /** Copies the list, fills in missing numbers and checks them. */
  public AfterNewsSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    if (windowMinutes < 10 || windowMinutes % 5 != 0) {
      throw new IllegalArgumentException(
          "after-news window-minutes must be whole 5 minute candles, at least 10");
    }
    if (baselineCandles < 3) {
      throw new IllegalArgumentException("after-news baseline-candles must be at least 3");
    }
    minSpikeRatio = minSpikeRatio == null ? new BigDecimal("1.5") : minSpikeRatio;
    buffer = buffer == null ? new BigDecimal("0.1") : buffer;
    minBodyShare = minBodyShare == null ? new BigDecimal("0.5") : minBodyShare;
  }

  /**
   * The defaults, for tests: on for gold and Bitcoin, one hour window, spike at least 1.5 times the
   * usual candle.
   *
   * @return the default settings
   */
  public static AfterNewsSettings defaults() {
    return new AfterNewsSettings(
        true,
        List.of("XAUTUSD", "BTCUSD"),
        60,
        12,
        new BigDecimal("1.5"),
        new BigDecimal("0.1"),
        new BigDecimal("0.5"));
  }

  /**
   * Tells whether the setup watches an instrument.
   *
   * @param symbol instrument symbol
   * @return {@code true} when on and listed
   */
  public boolean covers(String symbol) {
    return enabled && symbols.contains(symbol);
  }
}
