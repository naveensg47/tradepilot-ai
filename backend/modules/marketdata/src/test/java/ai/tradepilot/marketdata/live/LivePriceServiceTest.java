package ai.tradepilot.marketdata.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.StreamState;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.QueryTimeoutException;

/** Unit tests for {@link LivePriceService} with a mocked store and exchange. */
class LivePriceServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");

  private final LatestPriceStore store = mock(LatestPriceStore.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final List<Object> published = new ArrayList<>();
  private final ApplicationEventPublisher events = published::add;
  private final LivePriceProperties properties =
      new LivePriceProperties(
          true, List.of("btcusd", "XAUTUSD"), Duration.ofMinutes(10), Duration.ofSeconds(30));
  private final LivePriceService service =
      new LivePriceService(store, exchange, events, properties, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void normalisesConfiguredSymbols() {
    assertThat(service.symbols()).containsExactly("BTCUSD", "XAUTUSD");
  }

  @Test
  void cachesAndPublishesEveryTick() {
    Ticker tick = ticker("BTCUSD", NOW);

    service.onTicker(tick);

    verify(store).save(tick);
    assertThat(published).containsExactly(new TickerUpdatedEvent(tick));
    assertThat(service.status().lastTickAt()).isEqualTo(NOW);
  }

  @Test
  void stillPublishesWhenRedisIsDown() {
    Ticker tick = ticker("BTCUSD", NOW);
    doThrow(new QueryTimeoutException("redis down")).when(store).save(any());

    service.onTicker(tick);

    assertThat(published).containsExactly(new TickerUpdatedEvent(tick));
  }

  @Test
  void publishesStateChanges() {
    service.onStateChanged(StreamState.CONNECTED);

    assertThat(service.status().state()).isEqualTo(StreamState.CONNECTED);
    assertThat(published)
        .containsExactly(
            new PriceFeedStatusChangedEvent(new PriceFeedStatus(StreamState.CONNECTED, NOW, null)));
  }

  @Test
  void flagsOldOrUndatedPricesAsStale() {
    when(store.find("BTCUSD")).thenReturn(Optional.of(ticker("BTCUSD", NOW.minusSeconds(10))));
    when(store.find("XAUTUSD")).thenReturn(Optional.of(ticker("XAUTUSD", NOW.minusSeconds(31))));
    when(store.find("XRPUSD")).thenReturn(Optional.of(ticker("XRPUSD", null)));

    assertThat(service.latest("BTCUSD")).get().extracting(LivePrice::stale).isEqualTo(false);
    assertThat(service.latest("XAUTUSD")).get().extracting(LivePrice::stale).isEqualTo(true);
    assertThat(service.latest("XRPUSD")).get().extracting(LivePrice::stale).isEqualTo(true);
    assertThat(service.latest("SOLUSD")).isEmpty();
  }

  @Test
  void seedingSkipsSymbolsThatFail() {
    Ticker gold = ticker("XAUTUSD", NOW);
    when(exchange.getTicker("BTCUSD"))
        .thenThrow(new ExchangeException("boom", "timeout", true, null));
    when(exchange.getTicker("XAUTUSD")).thenReturn(gold);

    service.seedFromRest();

    verify(store).save(gold);
    assertThat(published).containsExactly(new TickerUpdatedEvent(gold));
  }

  @Test
  void seedingDoesNotOverwriteAFresherStreamPrice() {
    when(store.find("BTCUSD")).thenReturn(Optional.of(ticker("BTCUSD", NOW)));
    when(exchange.getTicker("XAUTUSD")).thenReturn(ticker("XAUTUSD", NOW));

    service.seedFromRest();

    verify(exchange, never()).getTicker("BTCUSD");
  }

  private static Ticker ticker(String symbol, Instant at) {
    BigDecimal price = new BigDecimal("67000");
    return new Ticker(symbol, price, price, price, price, BigDecimal.ONE, at);
  }
}
