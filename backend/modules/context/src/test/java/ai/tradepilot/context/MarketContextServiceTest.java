package ai.tradepilot.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.context.news.NewsService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Unit tests for the cached funding and open interest lookup. */
class MarketContextServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final MarketContextService service =
      new MarketContextService(exchange, mock(NewsService.class), Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void cachesForAMinute() {
    DerivativesStats stats =
        new DerivativesStats("BTCUSD", new BigDecimal("0.01"), null, null, null, null, NOW);
    when(exchange.getDerivativesStats("BTCUSD")).thenReturn(stats);

    assertThat(service.derivatives("BTCUSD")).contains(stats);
    assertThat(service.derivatives("BTCUSD")).contains(stats);
    verify(exchange, times(1)).getDerivativesStats("BTCUSD");
  }

  @Test
  void exchangeFailureMeansNoContextNotAnError() {
    when(exchange.getDerivativesStats("BTCUSD"))
        .thenThrow(new ExchangeException("down", "io_error", true, null));

    assertThat(service.derivatives("BTCUSD")).isEmpty();
  }
}
