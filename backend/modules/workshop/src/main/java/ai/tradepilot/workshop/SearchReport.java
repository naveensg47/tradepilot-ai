package ai.tradepilot.workshop;

import java.time.Instant;
import java.util.List;

/**
 * What a search found.
 *
 * @param tried strategies tried
 * @param from start of the longest price history used
 * @param to end of the prices
 * @param findings the picked ones, best first within a market and trade type
 */
public record SearchReport(int tried, Instant from, Instant to, List<Finding> findings) {}
