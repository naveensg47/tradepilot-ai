package ai.tradepilot.marketdata.live;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Live price settings, bound from {@code tradepilot.marketdata.live.*}.
 *
 * @param enabled switches the WebSocket feed and the Redis cache on or off
 * @param symbols instruments to stream, for example {@code BTCUSD}
 * @param cacheTtl how long a cached price survives without updates; stops the cache serving a price
 *     from hours ago after an outage
 * @param staleAfter a price older than this is flagged {@code stale} to callers and the UI
 */
@ConfigurationProperties("tradepilot.marketdata.live")
public record LivePriceProperties(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"BTCUSD", "XAUTUSD"}) List<String> symbols,
    @DefaultValue("10m") Duration cacheTtl,
    @DefaultValue("30s") Duration staleAfter) {

  /** Normalises symbols to upper case and validates the configuration at startup. */
  public LivePriceProperties {
    if (symbols == null || symbols.isEmpty()) {
      throw new IllegalArgumentException("tradepilot.marketdata.live.symbols must not be empty");
    }
    symbols = symbols.stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).distinct().toList();
  }
}
