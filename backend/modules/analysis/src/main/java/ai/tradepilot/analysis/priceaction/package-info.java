/**
 * Price action reading (ADR-0035): what a discretionary trader sees on a bare chart. Swing points
 * give the market structure (higher highs and lows, breaks and turns), the day's and the chart's
 * key levels give the places where orders sit, and the last candles' shapes (engulfing, rejection
 * wicks, momentum) show who won the fight at those places. From these the reader proposes one setup
 * (liquidity sweep, break and retest, momentum break, trend continuation) with the price that
 * proves it wrong (the stop) and the next level in its way (the target).
 *
 * <p>Pure logic on closed candles, no indicators library, no I/O; the live pipeline and the
 * backtest call the same code.
 */
package ai.tradepilot.analysis.priceaction;
