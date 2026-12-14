package ai.tradepilot.journal.notes;

import java.time.Instant;
import java.util.List;

/**
 * Table {@code trade_note}: why it exists. The numbers say what a trade did; only the trader can
 * say what they saw ("stopped out by a news spike", "entry was late"). One note per trade. Notes
 * are shown on the trade and read by the nightly review, so the AI turns them into lessons.
 *
 * @param tradeId the trade
 * @param note the trader's words, at most 1000 characters
 * @param tags short labels such as {@code news} or {@code late-entry}
 * @param updatedAt last change
 */
public record TradeNote(long tradeId, String note, List<String> tags, Instant updatedAt) {}
