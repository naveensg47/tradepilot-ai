/**
 * Strategy search (Phase 3c, ADR-0029): tries every combination of style, candle size, setup
 * family, parameters, stop and target on one to two years of candles, chooses by the older months
 * only and judges the choices on the newest, unseen months.
 */
package ai.tradepilot.backtest.research.search;
