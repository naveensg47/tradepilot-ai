package ai.tradepilot.context.sentiment;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The crypto Fear and Greed Index, under {@code tradepilot.context.fear-greed} (ADR-0028).
 *
 * @param enabled read the index at all
 * @param url the alternative.me endpoint
 * @param symbols instruments it applies to (crypto only; gold has no such index)
 */
@ConfigurationProperties("tradepilot.context.fear-greed")
public record FearGreedSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("https://api.alternative.me/fng/?limit=1") String url,
    @DefaultValue("BTCUSD") List<String> symbols) {}
