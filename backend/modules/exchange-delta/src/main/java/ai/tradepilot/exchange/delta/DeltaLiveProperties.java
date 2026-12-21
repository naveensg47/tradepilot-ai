package ai.tradepilot.exchange.delta;

import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the trader's real Delta account lives (ADR-0109), bound from {@code
 * tradepilot.exchange.delta.live.*}. The testnet keeps its settings in {@link DeltaProperties} and
 * {@link DeltaWebSocketProperties}; timeouts, retries and the rate limit are shared.
 *
 * @param baseUrl REST host of real-money Delta India
 * @param apiKey real-account key from {@code .env}; a key saved in Settings wins over it
 * @param apiSecret real-account secret from {@code .env}
 * @param websocketUrl price socket of real-money Delta India
 * @param topOfBookChannels best bid/ask channel names tried in order on the real exchange, which,
 *     unlike the testnet, offers the order book channels
 */
@ConfigurationProperties("tradepilot.exchange.delta.live")
public record DeltaLiveProperties(
    @DefaultValue("https://api.india.delta.exchange") URI baseUrl,
    String apiKey,
    String apiSecret,
    @DefaultValue("wss://socket.india.delta.exchange") URI websocketUrl,
    @DefaultValue({"ob_l1", "l1_orderbook", "l2_orderbook", "mark_price"})
        List<String> topOfBookChannels) {

  /** Copies the channel list; an empty list switches the fast feed off. */
  public DeltaLiveProperties {
    topOfBookChannels = topOfBookChannels == null ? List.of() : List.copyOf(topOfBookChannels);
  }

  /** The defaults with no key: used by tests and when nothing is configured. */
  public static DeltaLiveProperties defaults() {
    return new DeltaLiveProperties(
        URI.create("https://api.india.delta.exchange"),
        "",
        "",
        URI.create("wss://socket.india.delta.exchange"),
        List.of("ob_l1", "l1_orderbook", "l2_orderbook", "mark_price"));
  }

  /** Returns the real-account key from {@code .env}; may be unconfigured. */
  public DeltaCredentials credentials() {
    return new DeltaCredentials(apiKey, apiSecret);
  }

  /** Masks the secret so that the settings can be logged safely. */
  @Override
  public String toString() {
    return "DeltaLiveProperties[baseUrl=%s, apiKey=%s, websocketUrl=%s]"
        .formatted(baseUrl, credentials().maskedApiKey(), websocketUrl);
  }
}
