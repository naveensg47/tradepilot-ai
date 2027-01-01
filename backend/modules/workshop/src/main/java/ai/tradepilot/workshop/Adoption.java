package ai.tradepilot.workshop;

import java.time.Instant;

/**
 * A strategy the trader picked for one market and trade type.
 *
 * @param id database id
 * @param account key of the account
 * @param card the strategy
 * @param pastTest what its test on past prices said, in plain words
 * @param adoptedAt when it was picked
 * @param endedAt when it was replaced or stopped, or {@code null} while in use
 */
public record Adoption(
    long id,
    String account,
    StrategyCard card,
    String pastTest,
    Instant adoptedAt,
    Instant endedAt) {}
