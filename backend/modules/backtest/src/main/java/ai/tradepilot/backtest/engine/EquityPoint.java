package ai.tradepilot.backtest.engine;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The balance after a trade closed, for the equity curve.
 *
 * @param at when
 * @param equity balance in quote currency
 */
public record EquityPoint(Instant at, BigDecimal equity) {}
