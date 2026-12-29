package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Request body for {@code POST /v2/orders}. Prices are strings as Delta expects; {@code null}
 * fields are omitted.
 *
 * @param productId product id
 * @param productSymbol product symbol
 * @param size size in contracts
 * @param side {@code buy} or {@code sell}
 * @param orderType {@code limit_order} or {@code market_order}
 * @param limitPrice limit price, omitted for market orders
 * @param clientOrderId idempotency key (max 32 chars)
 * @param timeInForce {@code gtc} or {@code ioc}
 * @param reduceOnly reduce-only flag, omitted when false
 * @param bracketStopLossPrice optional bracket stop-loss trigger price
 * @param bracketTakeProfitPrice optional bracket take-profit trigger price
 * @param bracketStopTriggerMethod price source for bracket triggers, omitted without bracket
 * @param stopOrderType {@code stop_loss_order} for a stop placed on its own, else omitted
 * @param stopPrice trigger price of that stop
 * @param stopTriggerMethod price source of that stop's trigger
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DeltaPlaceOrderBody(
    @JsonProperty("product_id") long productId,
    @JsonProperty("product_symbol") String productSymbol,
    long size,
    String side,
    @JsonProperty("order_type") String orderType,
    @JsonProperty("limit_price") String limitPrice,
    @JsonProperty("client_order_id") String clientOrderId,
    @JsonProperty("time_in_force") String timeInForce,
    @JsonProperty("reduce_only") Boolean reduceOnly,
    @JsonProperty("bracket_stop_loss_price") String bracketStopLossPrice,
    @JsonProperty("bracket_take_profit_price") String bracketTakeProfitPrice,
    @JsonProperty("bracket_stop_trigger_method") String bracketStopTriggerMethod,
    @JsonProperty("stop_order_type") String stopOrderType,
    @JsonProperty("stop_price") String stopPrice,
    @JsonProperty("stop_trigger_method") String stopTriggerMethod) {}
