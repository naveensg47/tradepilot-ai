package ai.tradepilot.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for chart candle queries: database for the stored timeframe, cached exchange else. */
class CandleQueryServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-07T10:20:00Z");

  private final CandleRepository repository = mock(CandleRepository.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final MarketDataProperties properties =
      new MarketDataProperties(
          true, List.of("BTCUSD", "XAUTUSD"), List.of("1h"), 90, Duration.ofSeconds(15), 2);
  private final CandleQueryService service =
      new CandleQueryService(repository, exchange, properties, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void storedTimeframeComesFromTheDatabase() {
    List<Candle> stored = List.of(candle(Timeframe.H1, NOW.minus(Duration.ofHours(2))));
    when(repository.findLatest("BTCUSD", Timeframe.H1, NOW, 300)).thenReturn(stored);

    assertThat(service.recent("BTCUSD", Timeframe.H1, 300)).isEqualTo(stored);
    verifyNoInteractions(exchange);
  }

  @Test
  void otherTimeframesComeFromTheExchangeAndAreCached() {
    Instant to = Instant.parse("2026-12-07T10:30:00Z");
    Instant from = to.minus(Duration.ofMinutes(15 * 4));
    when(exchange.getCandles("XAUTUSD", Timeframe.M15, from, to))
        .thenReturn(List.of(candle(Timeframe.M15, from)));

    service.recent("XAUTUSD", Timeframe.M15, 4);
    List<Candle> second = service.recent("XAUTUSD", Timeframe.M15, 4);

    assertThat(second).hasSize(1);
    verify(exchange, times(1)).getCandles(any(), any(), any(), any());
  }

  @Test
  void neverReturnsACandleThatOpensAfterNow() {
    Instant to = Instant.parse("2026-12-07T10:21:00Z");
    Instant from = to.minus(Duration.ofMinutes(3));
    when(exchange.getCandles("BTCUSD", Timeframe.M1, from, to))
        .thenReturn(
            List.of(
                candle(Timeframe.M1, NOW.minus(Duration.ofMinutes(1))),
                candle(Timeframe.M1, NOW),
                candle(Timeframe.M1, NOW.plus(Duration.ofMinutes(1)))));

    List<Candle> bars = service.recent("BTCUSD", Timeframe.M1, 3);

    assertThat(bars)
        .extracting(Candle::openTime)
        .containsExactly(NOW.minus(Duration.ofMinutes(1)), NOW);
  }

  @Test
  void rejectsUnknownSymbolsAndBadLimits() {
    assertThatThrownBy(() -> service.recent("ETHUSD", Timeframe.H1, 10))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.recent("BTCUSD", Timeframe.H1, 5000))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static Candle candle(Timeframe timeframe, Instant openTime) {
    BigDecimal price = new BigDecimal("100");
    return new Candle("BTCUSD", timeframe, openTime, price, price, price, price, BigDecimal.ONE);
  }
}
