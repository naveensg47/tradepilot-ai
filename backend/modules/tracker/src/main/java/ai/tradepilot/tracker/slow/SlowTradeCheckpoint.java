package ai.tradepilot.tracker.slow;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * How far one instrument has been checked.
 *
 * <p><b>Table {@code slow_trade_checkpoint}</b> (Flyway V71). Why it exists: the computer sleeps
 * and restarts, and a multi-day trade must not miss the hours in between. The next check continues
 * from here, and prices from before the first check never start a trade.
 *
 * @param symbol instrument
 * @param openTime open time of the newest 1 hour candle checked
 * @param price its closing price
 */
public record SlowTradeCheckpoint(String symbol, Instant openTime, BigDecimal price) {}
