/**
 * Trading a past day as if it were happening now (ADR-0200): the rules and, when the user pays for
 * it, the AI decide at each moment with what was known then. Results are kept apart from real and
 * paper trades, and nothing here can place an order.
 */
package ai.tradepilot.backtest.pastday;
