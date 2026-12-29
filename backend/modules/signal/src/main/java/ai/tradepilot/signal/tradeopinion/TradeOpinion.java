package ai.tradepilot.signal.tradeopinion;

import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import java.time.Instant;

/**
 * The stored opinion on one trade (ADR-0175, table {@code trade_opinion}).
 *
 * @param tradeId the trade
 * @param givenAt when the AI was asked last
 * @param notes what it wrote, or why it could not
 */
public record TradeOpinion(long tradeId, Instant givenAt, TradeOpinionNotes notes) {}
