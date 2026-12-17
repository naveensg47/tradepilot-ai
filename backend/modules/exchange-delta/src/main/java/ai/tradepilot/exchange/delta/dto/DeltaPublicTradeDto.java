package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * One trade from {@code GET /v2/trades/{symbol}}, the public tape (ADR-0079).
 *
 * @param symbol instrument
 * @param price trade price
 * @param size size in contracts
 * @param buyerRole {@code taker} when the buyer crossed the spread, else {@code maker}
 * @param sellerRole {@code taker} when the seller crossed the spread, else {@code maker}
 * @param timestamp exchange time in Unix microseconds
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaPublicTradeDto(
    String symbol,
    BigDecimal price,
    BigDecimal size,
    @JsonProperty("buyer_role") String buyerRole,
    @JsonProperty("seller_role") String sellerRole,
    Long timestamp) {}
