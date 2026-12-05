package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Latest market snapshot for an instrument. Optional fields are {@code null} when the exchange does
 * not report them.
 *
 * @param symbol instrument symbol
 * @param lastPrice last traded price
 * @param markPrice mark price used for margin and liquidation
 * @param bestBid best bid price, may be {@code null}
 * @param bestAsk best ask price, may be {@code null}
 * @param volume24h rolling 24 hour volume
 * @param timestamp exchange time of the snapshot
 */
public record Ticker(
    String symbol,
    BigDecimal lastPrice,
    BigDecimal markPrice,
    BigDecimal bestBid,
    BigDecimal bestAsk,
    BigDecimal volume24h,
    Instant timestamp) {}
