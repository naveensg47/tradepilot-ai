package ai.tradepilot.context.closed;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Hourly prices of markets worldwide, under {@code tradepilot.context.world-prices} (ADR-0212).
 *
 * @param enabled whether they are read at all
 * @param urlTemplate endpoint with {@code {symbol}}
 * @param keep how long one answer serves every open page
 */
@ConfigurationProperties("tradepilot.context.world-prices")
public record WorldPriceSettings(
    @DefaultValue("true") boolean enabled, String urlTemplate, @DefaultValue("5m") Duration keep) {}
