package ai.tradepilot.notification.feed;

import java.time.Instant;

/**
 * How far the poller has read one feed source.
 *
 * @param lastId id of the last row handled
 * @param lastAt time of the last row handled, for sources read in time order; {@code null} for
 *     sources read by id only
 */
public record Cursor(long lastId, Instant lastAt) {}
