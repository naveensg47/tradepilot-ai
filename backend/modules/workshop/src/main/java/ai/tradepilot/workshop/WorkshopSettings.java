package ai.tradepilot.workshop;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under {@code tradepilot.workshop} (ADR-0201).
 *
 * @param enabled whether searches and the league run by themselves; the trader can always start a
 *     search
 */
@ConfigurationProperties("tradepilot.workshop")
public record WorkshopSettings(@DefaultValue("true") boolean enabled) {}
