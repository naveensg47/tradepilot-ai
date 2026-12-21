package ai.tradepilot.marketdata.live;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A new real-market price (ADR-0113): the price that ready-trade triggers and the trade manager
 * judge plans on. On the real account it is the exchange's own price; on the testnet it comes from
 * the real market's socket, and falls back to the testnet's price only while that socket is silent.
 *
 * @param symbol instrument
 * @param price mark price, else last trade
 * @param at when it arrived
 * @param realMarket {@code true} when the price is the real market's, {@code false} for the testnet
 *     fallback
 */
public record RealMarketPriceEvent(
    String symbol, BigDecimal price, Instant at, boolean realMarket) {}
