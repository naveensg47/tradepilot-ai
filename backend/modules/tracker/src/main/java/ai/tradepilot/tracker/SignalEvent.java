package ai.tradepilot.tracker;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One step of a signal's paper trade.
 *
 * <p><b>Table {@code signal_event}</b> (Flyway V6). Why it exists: an append-only history of each
 * signal's paper trade, so AI Insights can show how a signal played out and the debrief and
 * backtests can measure signal quality without any orders being placed.
 *
 * @param type what happened
 * @param price the price of the step (the level itself for entry, targets and stop)
 * @param at when it happened
 * @param source live price or candle replay
 */
public record SignalEvent(SignalEventType type, BigDecimal price, Instant at, PriceSource source) {}
