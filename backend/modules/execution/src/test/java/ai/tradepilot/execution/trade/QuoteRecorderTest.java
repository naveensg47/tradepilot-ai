package ai.tradepilot.execution.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.MarketDataStream;
import ai.tradepilot.common.exchange.ObservedQuote;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class QuoteRecorderTest {
  private static final Instant NOW = Instant.ofEpochSecond(500);
  private final JdbcClient jdbc = mock(JdbcClient.class);
  private final MarketDataStream stream = mock(MarketDataStream.class);
  private final QuoteRecorder recorder = fixture();

  @SuppressWarnings("unchecked")
  private QuoteRecorder fixture() {
    ObjectProvider<MarketDataStream> provider = mock(ObjectProvider.class);
    when(provider.getIfUnique()).thenReturn(stream);
    var capture = new QuoteRecorder(provider, jdbc, Clock.fixed(NOW, ZoneOffset.UTC));
    capture.afterSingletonsInstantiated();
    return capture;
  }

  @AfterEach
  void close() {
    recorder.close();
  }

  private static ObservedQuote quote(long age, long bid, long ask) {
    return new ObservedQuote(
        ExchangeVenue.TESTNET,
        "BTCUSD",
        "BOOK",
        BigDecimal.valueOf(bid),
        BigDecimal.valueOf(ask),
        NOW.minusSeconds(age),
        NOW);
  }

  @Test
  void onlyFreshCompleteQuotes() {
    assertThat(QuoteRecorder.valid(quote(5, 9, 10), NOW)).isTrue();
    assertThat(QuoteRecorder.valid(quote(6, 9, 10), NOW)).isFalse();
    assertThat(QuoteRecorder.valid(quote(-1, 9, 10), NOW)).isFalse();
    assertThat(QuoteRecorder.valid(quote(1, 0, 10), NOW)).isFalse();
    assertThat(QuoteRecorder.valid(quote(1, 11, 10), NOW)).isFalse();
    assertThat(
            QuoteRecorder.valid(
                new ObservedQuote(
                    ExchangeVenue.LIVE, "BTCUSD", "BOOK", null, BigDecimal.ONE, NOW, NOW),
                NOW))
        .isFalse();
  }

  @Test
  void bestEffortOnly() {
    when(stream.observedQuotes()).thenThrow(new IllegalStateException());
    assertThat(recorder.snapshot(TradeEventType.SENT)).isNull();
    verifyNoInteractions(jdbc);
  }

  @Test
  void deferredAndFailureIsolated() {
    when(stream.observedQuotes()).thenReturn(Map.of("BTCUSD", quote(1, 9, 10)));
    var frozen = recorder.snapshot(TradeEventType.FILLED);
    when(stream.observedQuotes()).thenReturn(Map.of());
    when(jdbc.sql(anyString())).thenThrow(new IllegalStateException());
    TransactionSynchronizationManager.initSynchronization();
    try {
      recorder.enqueue(7, TradeEventType.FILLED, NOW, frozen);
      verifyNoInteractions(jdbc);
      TransactionSynchronizationManager.getSynchronizations().getFirst().afterCommit();
      verify(jdbc, timeout(2000)).sql(contains("t.venue=:venue"));
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }
}
