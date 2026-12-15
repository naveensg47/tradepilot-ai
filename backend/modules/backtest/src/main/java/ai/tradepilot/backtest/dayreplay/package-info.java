/**
 * Day replay (ADR-0066): any past day of one instrument on the chart, with the AI's plans, the
 * triggers, the entries, the targets and the exits, in time order, for the frontend to play back at
 * 10x or faster. Reuses the trade-map replay's real-market 1-minute candles and its "what if it ran
 * to expiry" replay for plans that did not fire.
 */
package ai.tradepilot.backtest.dayreplay;
