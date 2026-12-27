package ai.tradepilot.context.impact;

import java.time.Instant;

/**
 * What one market did after one past release, in percent of the last price before it.
 *
 * @param time when it was released
 * @param symbol the market
 * @param max15 furthest distance either way within 15 minutes
 * @param max60 furthest distance either way within the first hour
 * @param end60 where the price stood after an hour, negative for lower
 * @param end240 where the price stood after four hours, negative for lower
 */
public record PastRelease(
    Instant time, String symbol, double max15, double max60, double end60, double end240) {}
