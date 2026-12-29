package ai.tradepilot.notification.feed;

import java.time.Instant;
import java.util.UUID;

/**
 * The trial of one new strategy (table {@code strategy_trial}, ADR-0148), as an alert needs it. The
 * parts of a playbook are on trial together and give one row.
 *
 * @param id the adoption; for a playbook the highest of its parts
 * @param userId owner
 * @param symbol instrument
 * @param style trading style name
 * @param strategyId fingerprint its name is made from: the playbook's, else the strategy's
 * @param family kind of strategy; {@code null} for a playbook, which has one kind per market type
 * @param open practice trades that were still running
 * @param closed finished practice trades
 * @param wins finished practice trades with a profit
 * @param totalR result of the finished ones after costs, in R (the amount risked on one trade)
 * @param endedAt when the trial ended; {@code null} while it goes on
 */
public record TrialRow(
    long id,
    UUID userId,
    String symbol,
    String style,
    String strategyId,
    String family,
    int open,
    int closed,
    int wins,
    double totalR,
    Instant endedAt) {}
