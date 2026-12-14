package ai.tradepilot.journal.performance;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Thresholds of the go-live readiness check, bound from {@code tradepilot.go-live.*} (ADR-0014
 * section 5, HLD "Go-live gate", ADR-0055).
 *
 * @param minTestnetTime how long the autopilot must have traded on the testnet
 * @param minTrades how many closed trades that must include, so the numbers are not luck
 * @param maxDrawdownPct the deepest fall allowed, as a percentage of the balance at its high
 * @param cleanOperationsFor how long ago the last mismatch with the exchange may have been
 */
@ConfigurationProperties("tradepilot.go-live")
public record GoLiveProperties(
    @DefaultValue("28d") Duration minTestnetTime,
    @DefaultValue("50") int minTrades,
    @DefaultValue("10") double maxDrawdownPct,
    @DefaultValue("14d") Duration cleanOperationsFor) {}
