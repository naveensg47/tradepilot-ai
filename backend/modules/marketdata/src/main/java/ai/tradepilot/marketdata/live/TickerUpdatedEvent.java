package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.domain.Ticker;

/**
 * Published for every live price update, before it is cached, so this is the fastest price in the
 * app. Anything that must react to price (trade manager, stop handling, signal tracker) listens
 * here, never to the UI stream or Redis (ADR-0020). It can fire many times per second per
 * instrument (each quote change and trade), so listeners must return quickly and hand slow work to
 * another thread.
 *
 * @param ticker the new price snapshot
 */
public record TickerUpdatedEvent(Ticker ticker) {}
