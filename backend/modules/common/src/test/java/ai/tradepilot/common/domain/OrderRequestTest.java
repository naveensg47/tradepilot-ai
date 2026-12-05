package ai.tradepilot.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link OrderRequest} validation. */
class OrderRequestTest {

  @Test
  void limitOrderRequiresPrice() {
    assertThatThrownBy(() ->
            new OrderRequest(
                "BTCUSD", OrderSide.BUY, OrderType.LIMIT, 1, null, "id-1", null, null, false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("limitPrice");
  }

  @Test
  void clientOrderIdLengthIsEnforced() {
    String tooLong = "x".repeat(OrderRequest.MAX_CLIENT_ORDER_ID_LENGTH + 1);
    assertThatThrownBy(() ->
            new OrderRequest(
                "BTCUSD", OrderSide.SELL, OrderType.MARKET, 1, null, tooLong, null, null, false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void bracketDetected() {
    var request =
        new OrderRequest(
            "BTCUSD",
            OrderSide.BUY,
            OrderType.LIMIT,
            2,
            new BigDecimal("90000"),
            "id-2",
            new BigDecimal("89000"),
            null,
            false);
    assertThat(request.hasBracket()).isTrue();
  }
}
