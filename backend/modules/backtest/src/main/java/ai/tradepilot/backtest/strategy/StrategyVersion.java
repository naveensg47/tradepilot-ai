package ai.tradepilot.backtest.strategy;

import java.time.Instant;

/**
 * Table {@code strategy_version}: why it exists: every backtest (and later every live trade) must
 * say exactly which rules produced it, so results of different rule sets are never mixed up. One
 * row per distinct {@link StrategyConfig}, found by its fingerprint (ADR-0027).
 *
 * @param id row id
 * @param fingerprint {@link StrategyConfig#fingerprint()}
 * @param config the rules
 * @param createdAt first time these rules were used
 */
public record StrategyVersion(
    long id, String fingerprint, StrategyConfig config, Instant createdAt) {}
