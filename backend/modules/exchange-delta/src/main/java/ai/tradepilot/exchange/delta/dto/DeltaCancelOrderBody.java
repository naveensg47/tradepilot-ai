package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Request body for {@code DELETE /v2/orders}.
 *
 * @param id exchange order id
 * @param productId product id the order belongs to
 */
public record DeltaCancelOrderBody(long id, @JsonProperty("product_id") long productId) {}
