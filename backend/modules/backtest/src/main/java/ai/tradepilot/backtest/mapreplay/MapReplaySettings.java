package ai.tradepilot.backtest.mapreplay;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Trade-map replay settings, under {@code tradepilot.map-replay} (ADR-0063). Fees and slippage come
 * from {@code tradepilot.backtest}, so the replay and the backtest charge the same costs.
 *
 * @param defaultDays days replayed when the request names none
 * @param maxDays longest range allowed (1-minute candles: about 1,440 a day per instrument)
 * @param timeStop time before TP1 after which a replayed trade closes, as the trade manager's time
 *     stop does on 5-minute trades (24 candles)
 * @param maxHold longest a replayed trade is held
 * @param fallbackTickSizes tick size per instrument, used for slippage only when the exchange
 *     cannot be asked (the replay must still run while the trading exchange is down)
 */
@ConfigurationProperties("tradepilot.map-replay")
public record MapReplaySettings(
    @DefaultValue("14") int defaultDays,
    @DefaultValue("30") int maxDays,
    @DefaultValue("120m") Duration timeStop,
    @DefaultValue("24h") Duration maxHold,
    Map<String, BigDecimal> fallbackTickSizes) {

  /** Never null. */
  public MapReplaySettings {
    fallbackTickSizes = fallbackTickSizes == null ? Map.of() : Map.copyOf(fallbackTickSizes);
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in {@code application.yml}
   */
  public static MapReplaySettings defaults() {
    return new MapReplaySettings(
        14,
        30,
        Duration.ofMinutes(120),
        Duration.ofHours(24),
        Map.of("XAUTUSD", new BigDecimal("0.01"), "BTCUSD", new BigDecimal("0.5")));
  }
}
