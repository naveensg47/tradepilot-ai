package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.exchange.delta.dto.DeltaPublicTradeDto;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Mapping Delta's public tape: the taker's side, microsecond times, incomplete rows skipped. */
class DeltaRecentTradesTest {

  private static DeltaPublicTradeDto dto(String buyer, String seller, String size, Long micros) {
    return new DeltaPublicTradeDto(
        "BTCUSD",
        new BigDecimal("44745.5"),
        size == null ? null : new BigDecimal(size),
        buyer,
        seller,
        micros);
  }

  @Test
  void theTakerDecidesTheSide() {
    TakerTrade buy =
        DeltaRecentTrades.toTrade("BTCUSD", dto("taker", "maker", "6", 1797475864000123L))
            .orElseThrow();
    TakerTrade sell =
        DeltaRecentTrades.toTrade("BTCUSD", dto("maker", "taker", "320", 1797475863000000L))
            .orElseThrow();

    assertThat(buy.side()).isEqualTo(TakerTrade.Side.BUY);
    assertThat(buy.at()).isEqualTo(Instant.ofEpochSecond(1797475864L, 123_000L));
    assertThat(sell.side()).isEqualTo(TakerTrade.Side.SELL);
    assertThat(sell.size()).isEqualByComparingTo("320");
  }

  @Test
  void rowsWithoutATakerSizeOrTimeAreSkipped() {
    assertThat(DeltaRecentTrades.toTrade("BTCUSD", dto("maker", "maker", "1", 1L))).isEmpty();
    assertThat(DeltaRecentTrades.toTrade("BTCUSD", dto("taker", "maker", null, 1L))).isEmpty();
    assertThat(DeltaRecentTrades.toTrade("BTCUSD", dto("taker", "maker", "0", 1L))).isEmpty();
    assertThat(DeltaRecentTrades.toTrade("BTCUSD", dto("taker", "maker", "1", null))).isEmpty();
  }
}
