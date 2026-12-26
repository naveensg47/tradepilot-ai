/**
 * Sizing by recent results (ADR-0138): a market and trade type that has been losing after fees
 * trades at half size until its results recover. It only ever lowers risk and never blocks a trade.
 */
package ai.tradepilot.risk.results;
