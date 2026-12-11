package ai.tradepilot.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.HistoricalCandleSource;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Tests choosing the candle source for analysis and charts (ADR-0034). */
class CandleFeedTest {

  private static final Instant FROM = Instant.parse("2026-12-11T00:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-11T01:00:00Z");

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final HistoricalCandleSource real = mock(HistoricalCandleSource.class);

  @Test
  void readsTheRealMarketByDefault() {
    when(real.name()).thenReturn("delta:api.india.delta.exchange");
    CandleFeed feed = new CandleFeed(exchange, real, new AnalysisCandlesSettings(null));

    feed.candles("XAUTUSD", Timeframe.M5, FROM, TO);

    verify(real).getCandles("XAUTUSD", Timeframe.M5, FROM, TO);
    verifyNoInteractions(exchange);
    assertThat(feed.name()).isEqualTo("delta:api.india.delta.exchange");
  }

  @Test
  void canStillReadTheTradingExchange() {
    CandleFeed feed =
        new CandleFeed(
            exchange, real, new AnalysisCandlesSettings(AnalysisCandlesSettings.Source.EXCHANGE));

    feed.candles("XAUTUSD", Timeframe.M5, FROM, TO);

    verify(exchange).getCandles("XAUTUSD", Timeframe.M5, FROM, TO);
    assertThat(feed.name()).isEqualTo("exchange");
  }
}
