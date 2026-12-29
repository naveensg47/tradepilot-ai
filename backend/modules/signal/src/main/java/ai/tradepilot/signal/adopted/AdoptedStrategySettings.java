package ai.tradepilot.signal.adopted;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the adopted strategies, bound from {@code tradepilot.signal.adopted.*} (ADR-0143).
 *
 * @param aiMustAgreeOnTestnet {@code true} trades a signal on the testnet only when the AI agrees;
 *     with the real account the AI must always agree
 */
@ConfigurationProperties("tradepilot.signal.adopted")
public record AdoptedStrategySettings(@DefaultValue("false") boolean aiMustAgreeOnTestnet) {}
