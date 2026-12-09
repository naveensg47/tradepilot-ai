package ai.tradepilot.exchange.delta.dto;

/**
 * Request body for {@code POST /v2/products/{product_id}/orders/leverage}.
 *
 * @param leverage order leverage as a string, for example {@code "5"}
 */
public record DeltaLeverageBody(String leverage) {}
