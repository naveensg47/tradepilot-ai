/**
 * Live prices: keeps the latest ticker of each followed instrument in Redis, fed by the exchange's
 * {@link ai.tradepilot.common.exchange.MarketDataStream}, and publishes {@link
 * ai.tradepilot.marketdata.live.TickerUpdatedEvent} for other modules (signal tracking, the web UI
 * stream). Entry point for readers: {@link ai.tradepilot.marketdata.live.LivePriceService}.
 */
package ai.tradepilot.marketdata.live;
