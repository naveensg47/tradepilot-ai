package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.exchange.delta.dto.DeltaOrderDto;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link DeltaMapper} edge cases. */
class DeltaMapperTest {

  @Test
  void parsesTimestampsInAllObservedUnits() {
    Instant expected = Instant.ofEpochSecond(1725865012L);
    assertThat(DeltaMapper.parseTimestamp("1725865012")).isEqualTo(expected);
    assertThat(DeltaMapper.parseTimestamp("1725865012000")).isEqualTo(expected);
    assertThat(DeltaMapper.parseTimestamp("1725865012000000")).isEqualTo(expected);
    assertThat(DeltaMapper.parseTimestamp("2024-09-09T06:56:52Z")).isEqualTo(expected);
    assertThat(DeltaMapper.parseTimestamp("garbage")).isNull();
    assertThat(DeltaMapper.parseTimestamp(null)).isNull();
  }

  @Test
  void closedOrderIsFilledOnlyWhenNothingUnfilled() {
    assertThat(DeltaMapper.toOrder(order("closed", 0)).state()).isEqualTo(OrderState.FILLED);
    assertThat(DeltaMapper.toOrder(order("closed", 3)).state()).isEqualTo(OrderState.CANCELLED);
    assertThat(DeltaMapper.toOrder(order("weird", 0)).state()).isEqualTo(OrderState.UNKNOWN);
  }

  private static DeltaOrderDto order(String state, long unfilled) {
    return new DeltaOrderDto(
        1L,
        "cid",
        "BTCUSD",
        "buy",
        "limit_order",
        5L,
        unfilled,
        BigDecimal.TEN,
        state,
        null,
        null,
        null,
        null,
        null);
  }

  @Test
  void mapsStopKindAndFillDetails() {
    var dto =
        new DeltaOrderDto(
            2L,
            null,
            "BTCUSD",
            "sell",
            "market_order",
            5L,
            0L,
            null,
            "closed",
            null,
            new BigDecimal("95000"),
            new BigDecimal("1.25"),
            true,
            "stop_loss_order");

    var order = DeltaMapper.toOrder(dto);

    assertThat(order.isStopLoss()).isTrue();
    assertThat(order.filledSize()).isEqualTo(5);
    assertThat(order.averageFillPrice()).isEqualByComparingTo("95000");
    assertThat(order.commission()).isEqualByComparingTo("1.25");
    assertThat(order.reduceOnly()).isTrue();
    assertThat(DeltaMapper.toStopKind("take_profit_order")).isEqualTo(StopKind.TAKE_PROFIT);
    assertThat(DeltaMapper.toStopKind("trailing_stop")).isEqualTo(StopKind.OTHER);
    assertThat(DeltaMapper.toStopKind(null)).isNull();
  }
}
