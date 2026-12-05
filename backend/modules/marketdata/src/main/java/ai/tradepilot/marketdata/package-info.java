/**
 * Market data module: candle backfill, storage in TimescaleDB and {@link
 * ai.tradepilot.marketdata.CandleClosedEvent} publication. Live WebSocket prices and the Redis
 * price cache arrive in Phase 1.
 */
package ai.tradepilot.marketdata;
