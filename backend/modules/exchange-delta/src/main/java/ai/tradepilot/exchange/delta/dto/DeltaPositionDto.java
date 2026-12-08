package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * Subset of Delta's margined position object ({@code GET /v2/positions/margined}).
 *
 * @param productId product id
 * @param productSymbol product symbol
 * @param size signed size in contracts (negative for short)
 * @param entryPrice average entry price
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaPositionDto(
    @JsonProperty("product_id") long productId,
    @JsonProperty("product_symbol") String productSymbol,
    long size,
    @JsonProperty("entry_price") BigDecimal entryPrice) {}
