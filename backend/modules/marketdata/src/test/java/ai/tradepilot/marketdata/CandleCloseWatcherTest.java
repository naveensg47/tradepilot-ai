package ai.tradepilot.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Unit tests for candle-close detection, backfill and event publication. */
class CandleCloseWatcherTest {

  private static final Instant NOW = Instant.parse("2026-12-02T11:00:07Z");
  private static final Instant LAST_CLOSED = Instant.parse("2026-12-02T10:00:00Z");

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final CandleRepository repository = mock(CandleRepository.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private CandleCloseWatcher watcher;

  @BeforeEach
  void setUp() {
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    var properties = new MarketDataProperties(true, "BTCUSD", "1h", 30, Duration.ofSeconds(15), 2);
    watcher =
        new CandleCloseWatcher(
            new CandleIngestor(exchange, repository, clock), repository, events, properties, clock);
    when(repository.upsertAll(anyList())).thenAnswer(inv -> inv.<List<?>>getArgument(0).size());
  }

  @Test
  void doesNothingWhenUpToDate() {
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1))
        .thenReturn(Optional.of(LAST_CLOSED));

    assertThat(watcher.checkForClosedCandle()).isEmpty();
    verifyNoInteractions(exchange, events);
  }

  @Test
  void publishesEventForNewlyClosedCandleAndStoresOnlyClosedOnes() {
    Instant previous = LAST_CLOSED.minus(Duration.ofHours(1));
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1)).thenReturn(Optional.of(previous));
    Instant forming = LAST_CLOSED.plus(Duration.ofHours(1));
    when(exchange.getCandles(eq("BTCUSD"), eq(Timeframe.H1), eq(LAST_CLOSED), eq(forming)))
        .thenReturn(List.of(candle(LAST_CLOSED), candle(forming)));

    Optional<Candle> announced = watcher.checkForClosedCandle();

    assertThat(announced).map(Candle::openTime).contains(LAST_CLOSED);
    verify(repository).upsertAll(List.of(candle(LAST_CLOSED)));
    verify(events).publishEvent(new CandleClosedEvent(candle(LAST_CLOSED), NOW));
  }

  @Test
  void backfillsHistoryOnFirstStartAndAnnouncesOnlyTheLatest() {
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1)).thenReturn(Optional.empty());
    Instant backfillStart = Timeframe.H1.floor(NOW.minus(Duration.ofDays(30)));
    when(exchange.getCandles(eq("BTCUSD"), eq(Timeframe.H1), eq(backfillStart), any()))
        .thenReturn(List.of(candle(backfillStart), candle(LAST_CLOSED)));

    watcher.checkForClosedCandle();

    verify(events).publishEvent(new CandleClosedEvent(candle(LAST_CLOSED), NOW));
    verify(events, never()).publishEvent(new CandleClosedEvent(candle(backfillStart), NOW));
  }

  @Test
  void waitsWhenExchangeHasNotPublishedTheCandleYet() {
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1))
        .thenReturn(Optional.of(LAST_CLOSED.minus(Duration.ofHours(1))));
    when(exchange.getCandles(any(), any(), any(), any())).thenReturn(List.of());

    assertThat(watcher.checkForClosedCandle()).isEmpty();
    verifyNoInteractions(events);
  }

  @Test
  void pollSwallowsExchangeFailuresSoTheSchedulerKeepsRunning() {
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1)).thenReturn(Optional.empty());
    when(exchange.getCandles(any(), any(), any(), any()))
        .thenThrow(new ExchangeException("down", "io_error", true, null));

    watcher.poll();

    verifyNoInteractions(events);
  }

  private static Candle candle(Instant openTime) {
    return new Candle(
        "BTCUSD",
        Timeframe.H1,
        openTime,
        new BigDecimal("100"),
        new BigDecimal("110"),
        new BigDecimal("90"),
        new BigDecimal("105"),
        new BigDecimal("7"));
  }
}
