package ai.tradepilot.backtest.dayreplay;

import java.time.Instant;

/**
 * A target reached by a trade (a {@code trade_event} PARTIAL_EXIT note written by the trade
 * manager, "Target N (x) reached at y.").
 *
 * @param tradeId the trade
 * @param at when
 * @param detail the trade manager's note
 */
public record DayTargetHit(long tradeId, Instant at, String detail) {}
