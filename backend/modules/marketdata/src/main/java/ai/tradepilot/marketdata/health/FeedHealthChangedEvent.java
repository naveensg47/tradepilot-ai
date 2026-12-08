package ai.tradepilot.marketdata.health;

/**
 * Published when the latency watchdog pauses or resumes entries.
 *
 * @param health the new snapshot
 */
public record FeedHealthChangedEvent(FeedHealth health) {}
