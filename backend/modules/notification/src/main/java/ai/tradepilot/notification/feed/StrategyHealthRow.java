package ai.tradepilot.notification.feed;

/**
 * One health check that did something to an adopted strategy (table {@code strategy_health},
 * ADR-0067), as an alert needs it.
 *
 * @param id row id
 * @param symbol instrument
 * @param style trading style name
 * @param action {@code REPLACED}, {@code RETIRED} or {@code SUGGESTED}
 * @param description the old rules in short
 * @param reason why it was judged weakening or broken
 * @param outcome what was done
 */
public record StrategyHealthRow(
    long id,
    String symbol,
    String style,
    String action,
    String description,
    String reason,
    String outcome) {}
