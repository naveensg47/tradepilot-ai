package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * Subset of Delta's fill object.
 *
 * @param orderId id of the order that filled (Delta sends it as text)
 * @param productSymbol product symbol
 * @param side {@code buy} or {@code sell}
 * @param size contracts filled
 * @param price fill price
 * @param createdAt time of the fill (microseconds since epoch, or ISO-8601)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaFillDto(
    @JsonProperty("order_id") String orderId,
    @JsonProperty("product_symbol") String productSymbol,
    String side,
    long size,
    BigDecimal price,
    @JsonProperty("created_at") String createdAt) {}
