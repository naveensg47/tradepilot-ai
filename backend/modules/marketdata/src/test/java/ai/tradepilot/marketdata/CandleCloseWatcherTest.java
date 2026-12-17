package ai.tradepilot.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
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
import org.mockito.InOrder;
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
    var properties =
        new MarketDataProperties(
            true, List.of("BTCUSD", "XAUTUSD"), List.of("1h"), 30, Duration.ofSeconds(15), 2);
    watcher =
        new CandleCloseWatcher(
            new CandleIngestor(exchange, repository, clock), repository, events, properties, clock);
    when(repository.upsertAll(anyList())).thenAnswer(inv -> inv.<List<?>>getArgument(0).size());
    // stored candles already came from this feed, unless a test says otherwise (ADR-0034)
    when(repository.findSource(any(), any())).thenReturn(Optional.of(CandleFeed.EXCHANGE_NAME));
  }

  @Test
  void doesNothingWhenUpToDate() {
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1))
        .thenReturn(Optional.of(LAST_CLOSED));

    assertThat(watcher.checkForClosedCandle("BTCUSD", Timeframe.H1)).isEmpty();
    verifyNoInteractions(exchange, events);
  }

  @Test
  void publishesEventForNewlyClosedCandleAndStoresOnlyClosedOnes() {
    Instant previous = LAST_CLOSED.minus(Duration.ofHours(1));
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1)).thenReturn(Optional.of(previous));
    Instant forming = LAST_CLOSED.plus(Duration.ofHours(1));
    when(exchange.getCandles(eq("BTCUSD"), eq(Timeframe.H1), eq(LAST_CLOSED), eq(forming)))
        .thenReturn(List.of(candle(LAST_CLOSED), candle(forming)));

    Optional<Candle> announced = watcher.checkForClosedCandle("BTCUSD", Timeframe.H1);

    assertThat(announced).map(Candle::openTime).contains(LAST_CLOSED);
    verify(repository).upsertAll(List.of(candle(LAST_CLOSED)));
    verify(events).publishEvent(new CandleClosedEvent(candle(LAST_CLOSED), NOW));
  }

  @Test
  void backfillsHistoryOnFirstStartAndAnnouncesOnlyTheLatest() {
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1)).thenReturn(Optional.empty());
    Instant backfillStart =
        Timeframe.H1.floor(NOW.minus(Duration.ofDays(30)).minus(Duration.ofHours(300)));
    when(exchange.getCandles(eq("BTCUSD"), eq(Timeframe.H1), eq(backfillStart), any()))
        .thenReturn(List.of(candle(backfillStart), candle(LAST_CLOSED)));

    watcher.checkForClosedCandle("BTCUSD", Timeframe.H1);

    verify(events).publishEvent(new CandleClosedEvent(candle(LAST_CLOSED), NOW));
    verify(events, never()).publishEvent(new CandleClosedEvent(candle(backfillStart), NOW));
  }

  @Test
  void waitsWhenExchangeHasNotPublishedTheCandleYet() {
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1))
        .thenReturn(Optional.of(LAST_CLOSED.minus(Duration.ofHours(1))));
    when(exchange.getCandles(any(), any(), any(), any())).thenReturn(List.of());

    assertThat(watcher.checkForClosedCandle("BTCUSD", Timeframe.H1)).isEmpty();
    verifyNoInteractions(events);
  }

  @Test
  void pollSwallowsExchangeFailuresSoTheSchedulerKeepsRunning() {
    when(repository.findLatestOpenTime(any(), eq(Timeframe.H1))).thenReturn(Optional.empty());
    when(exchange.getCandles(any(), any(), any(), any()))
        .thenThrow(new ExchangeException("down", "io_error", true, null));

    watcher.poll();

    verifyNoInteractions(events);
  }

  @Test
  void aFailingSymbolDoesNotBlockTheOthers() {
    Instant previous = LAST_CLOSED.minus(Duration.ofHours(1));
    when(repository.findLatestOpenTime(any(), eq(Timeframe.H1))).thenReturn(Optional.of(previous));
    when(repository.findEarliestOpenTime(any(), eq(Timeframe.H1))).thenReturn(Optional.empty());
    when(exchange.getCandles(eq("BTCUSD"), any(), any(), any()))
        .thenThrow(new ExchangeException("down", "io_error", true, null));
    Candle gold = candle("XAUTUSD", LAST_CLOSED);
    when(exchange.getCandles(eq("XAUTUSD"), any(), any(), any())).thenReturn(List.of(gold));

    List<Candle> announced = watcher.checkForClosedCandles();

    assertThat(announced).containsExactly(gold);
    verify(events).publishEvent(new CandleClosedEvent(gold, NOW));
  }

  @Test
  void topsUpOlderHistoryOncePerSymbol() {
    when(repository.findLatestOpenTime(any(), eq(Timeframe.H1)))
        .thenReturn(Optional.of(LAST_CLOSED));
    Instant earliest = LAST_CLOSED.minus(Duration.ofDays(10));
    when(repository.findEarliestOpenTime(any(), eq(Timeframe.H1)))
        .thenReturn(Optional.of(earliest));
    Instant wanted =
        Timeframe.H1.floor(NOW.minus(Duration.ofDays(30)).minus(Duration.ofHours(300)));
    when(exchange.getCandles(any(), any(), any(), any())).thenReturn(List.of());

    watcher.checkForClosedCandles();
    watcher.checkForClosedCandles();

    verify(exchange).getCandles("BTCUSD", Timeframe.H1, wanted, earliest);
    verify(exchange).getCandles("XAUTUSD", Timeframe.H1, wanted, earliest);
  }

  @Test
  void reloadsTheWholeHistoryOnceWhenTheSourceChanged() {
    when(repository.findSource(any(), any())).thenReturn(Optional.of("delta:testnet"));
    when(repository.findLatestOpenTime(any(), eq(Timeframe.H1)))
        .thenReturn(Optional.of(LAST_CLOSED));
    Instant wanted =
        Timeframe.H1.floor(NOW.minus(Duration.ofDays(30)).minus(Duration.ofHours(300)));
    when(exchange.getCandles(any(), any(), any(), any())).thenReturn(List.of());

    watcher.checkForClosedCandles();
    watcher.checkForClosedCandles();

    verify(exchange).getCandles("BTCUSD", Timeframe.H1, wanted, NOW);
    verify(repository).saveSource("BTCUSD", Timeframe.H1, CandleFeed.EXCHANGE_NAME);
    verify(repository).saveSource("XAUTUSD", Timeframe.H1, CandleFeed.EXCHANGE_NAME);
  }

  @Test
  void checksEveryConfiguredCandleSizeOnItsOwnClock() {
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    var properties =
        new MarketDataProperties(
            true, List.of("BTCUSD"), List.of("4h", "15m", "1h"), 30, Duration.ofSeconds(15), 2);
    var multi =
        new CandleCloseWatcher(
            new CandleIngestor(exchange, repository, clock), repository, events, properties, clock);
    // 11:00:07 UTC: a 15 min and a 1 hour candle just closed; the 4 hour candle closes at 12:00.
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.M15))
        .thenReturn(Optional.of(Instant.parse("2026-12-02T10:30:00Z")));
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1))
        .thenReturn(Optional.of(LAST_CLOSED.minus(Duration.ofHours(1))));
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H4))
        .thenReturn(Optional.of(Instant.parse("2026-12-02T04:00:00Z")));
    when(repository.findEarliestOpenTime(any(), any())).thenReturn(Optional.empty());
    Candle quarter =
        new Candle(
            "BTCUSD",
            Timeframe.M15,
            Instant.parse("2026-12-02T10:45:00Z"),
            BigDecimal.ONE,
            BigDecimal.ONE,
            BigDecimal.ONE,
            BigDecimal.ONE,
            BigDecimal.ONE);
    when(exchange.getCandles(eq("BTCUSD"), eq(Timeframe.M15), any(), any()))
        .thenReturn(List.of(quarter));
    when(exchange.getCandles(eq("BTCUSD"), eq(Timeframe.H1), any(), any()))
        .thenReturn(List.of(candle(LAST_CLOSED)));

    List<Candle> announced = multi.checkForClosedCandles();

    assertThat(announced).containsExactly(quarter, candle(LAST_CLOSED));
    verify(exchange, never()).getCandles(eq("BTCUSD"), eq(Timeframe.H4), any(), any());
    // R08: the 1 hour candle that closed at the same moment is stored before the 15 min close is
    // announced, so the 15 min read sees the bigger chart complete; announcements shortest first.
    InOrder order = inOrder(repository, events);
    order.verify(repository).upsertAll(List.of(candle(LAST_CLOSED)));
    order.verify(events).publishEvent(new CandleClosedEvent(quarter, NOW));
    order.verify(events).publishEvent(new CandleClosedEvent(candle(LAST_CLOSED), NOW));
  }

  @Test
  void aCloseSeenAfterTheLimitIsAnnouncedAsLate() {
    Instant late = LAST_CLOSED.plus(Duration.ofHours(1)).plus(Duration.ofMinutes(3));
    Clock clock = Clock.fixed(late, ZoneOffset.UTC);
    var properties =
        new MarketDataProperties(
            true,
            List.of("BTCUSD"),
            List.of("1h"),
            30,
            Duration.ofSeconds(15),
            2,
            Duration.ofSeconds(90));
    var slow =
        new CandleCloseWatcher(
            new CandleIngestor(exchange, repository, clock), repository, events, properties, clock);
    when(repository.findLatestOpenTime("BTCUSD", Timeframe.H1))
        .thenReturn(Optional.of(LAST_CLOSED.minus(Duration.ofHours(1))));
    when(exchange.getCandles(eq("BTCUSD"), eq(Timeframe.H1), any(), any()))
        .thenReturn(List.of(candle(LAST_CLOSED)));

    assertThat(slow.checkForClosedCandle("BTCUSD", Timeframe.H1)).isPresent();

    CandleClosedEvent event = new CandleClosedEvent(candle(LAST_CLOSED), late, true);
    verify(events).publishEvent(event);
    assertThat(event.lag()).isEqualTo(Duration.ofMinutes(3));
  }

  @Test
  void aCloseSeenWithinTheLimitIsNotLate() {
    Candle c = candle(LAST_CLOSED);
    Instant closes = LAST_CLOSED.plus(Duration.ofHours(1));

    assertThat(CandleClosedEvent.seen(c, closes.plusSeconds(90), Duration.ofSeconds(90)).late())
        .isFalse();
    assertThat(CandleClosedEvent.seen(c, closes.plusSeconds(91), Duration.ofSeconds(90)).late())
        .isTrue();
  }

  private static Candle candle(Instant openTime) {
    return candle("BTCUSD", openTime);
  }

  private static Candle candle(String symbol, Instant openTime) {
    return new Candle(
        symbol,
        Timeframe.H1,
        openTime,
        new BigDecimal("100"),
        new BigDecimal("110"),
        new BigDecimal("90"),
        new BigDecimal("105"),
        new BigDecimal("7"));
  }
}
