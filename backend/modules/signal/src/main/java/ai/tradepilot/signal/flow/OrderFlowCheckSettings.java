package ai.tradepilot.signal.flow;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the buyers vs sellers check, bound from {@code tradepilot.signal.order-flow-check.*}
 * (ADR-0079).
 *
 * @param enabled {@code true} skips entries while the other side is in control
 */
@ConfigurationProperties("tradepilot.signal.order-flow-check")
public record OrderFlowCheckSettings(@DefaultValue("true") boolean enabled) {}
