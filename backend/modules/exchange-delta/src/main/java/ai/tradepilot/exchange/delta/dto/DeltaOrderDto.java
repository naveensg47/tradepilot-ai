package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * Subset of Delta's order object.
 *
 * @param id exchange order id
 * @param clientOrderId client-supplied idempotency key
 * @param productSymbol product symbol
 * @param side {@code buy} or {@code sell}
 * @param orderType {@code limit_order} or {@code market_order}
 * @param size original size in contracts
 * @param unfilledSize remaining size
 * @param limitPrice limit price
 * @param state {@code open}, {@code pending}, {@code closed} or {@code cancelled}
 * @param createdAt creation time (microseconds since epoch, or ISO-8601)
 * @param averageFillPrice average price of the filled part, {@code null} until a fill
 * @param paidCommission fees paid so far
 * @param reduceOnly reduce-only flag
 * @param stopOrderType {@code stop_loss_order}, {@code take_profit_order} or {@code null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaOrderDto(
    long id,
    @JsonProperty("client_order_id") String clientOrderId,
    @JsonProperty("product_symbol") String productSymbol,
    String side,
    @JsonProperty("order_type") String orderType,
    long size,
    @JsonProperty("unfilled_size") long unfilledSize,
    @JsonProperty("limit_price") BigDecimal limitPrice,
    String state,
    @JsonProperty("created_at") String createdAt,
    @JsonProperty("average_fill_price") BigDecimal averageFillPrice,
    @JsonProperty("paid_commission") BigDecimal paidCommission,
    @JsonProperty("reduce_only") Boolean reduceOnly,
    @JsonProperty("stop_order_type") String stopOrderType) {}
