package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Request body for {@code PUT /v2/orders} that moves the trigger price of a stop order (the trade
 * manager's break-even and trailing stop).
 *
 * @param id exchange order id of the stop order
 * @param productId product id the order belongs to
 * @param stopPrice new trigger price as a plain decimal string
 */
public record DeltaEditStopBody(
    long id,
    @JsonProperty("product_id") long productId,
    @JsonProperty("stop_price") String stopPrice) {}
