package ai.tradepilot.signal.pipeline;

import java.time.Instant;

/**
 * A market that takes no new trades right now, and until when (ADR-0119, amendment 1).
 *
 * @param symbol instrument symbol
 * @param reason why, in the words stored with a skipped candle
 * @param holiday the holiday that pauses it, or {@code null} for a weekend
 * @param reopensAt when reads start again, or {@code null} when that is more than {@link
 *     MarketHours#LOOK_AHEAD} away
 */
public record MarketClosure(String symbol, String reason, String holiday, Instant reopensAt) {}
