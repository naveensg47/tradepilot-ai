package ai.tradepilot.marketdata.live;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Real-market prices next to the testnet (ADR-0113), bound from {@code
 * tradepilot.marketdata.real-market-prices.*}.
 *
 * @param enabled open the real market's price socket while trading on the testnet; off means every
 *     trigger and stop is judged on the testnet's prices, as before
 * @param staleAfter a real-market price older than this is not used; the testnet's price stands in
 */
@ConfigurationProperties("tradepilot.marketdata.real-market-prices")
public record RealMarketPriceSettings(
    @DefaultValue("true") boolean enabled, @DefaultValue("5s") Duration staleAfter) {

  /** The defaults: on, five seconds. */
  public static RealMarketPriceSettings defaults() {
    return new RealMarketPriceSettings(true, Duration.ofSeconds(5));
  }
}
