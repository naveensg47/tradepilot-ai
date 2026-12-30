package ai.tradepilot.execution.trade;

import ai.tradepilot.common.exchange.MarketDataStream;
import ai.tradepilot.common.exchange.ObservedQuote;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Best-effort observer. Never wait for evidence storage or read the exchange on the order path. */
@Component
final class QuoteRecorder implements SmartInitializingSingleton {
  private static final Logger log = LoggerFactory.getLogger(QuoteRecorder.class);
  private final ObjectProvider<MarketDataStream> streams;
  private final JdbcClient jdbc;
  private final Clock clock;
  private volatile MarketDataStream stream;
  private final ThreadPoolExecutor writer =
      new ThreadPoolExecutor(
          0,
          1,
          30,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(256),
          Thread.ofPlatform().daemon().name("execution-evidence").factory());

  /** The stream is looked up later, so the trade store never waits for it at start-up. */
  QuoteRecorder(ObjectProvider<MarketDataStream> streams, JdbcClient jdbc, Clock clock) {
    this.streams = streams;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** Finds the price stream once every bean exists. */
  @Override
  public void afterSingletonsInstantiated() {
    stream = streams.getIfUnique();
  }

  /** Takes no new quotes; the daemon thread ends with the application. */
  @PreDestroy
  void close() {
    writer.shutdown();
  }

  /** The quotes held in memory at one moment. */
  record Snapshot(Instant at, Map<String, ObservedQuote> quotes) {}

  /** Copies the quotes in memory for the events worth measuring, otherwise {@code null}. */
  Snapshot snapshot(TradeEventType type) {
    if (stream == null
        || !(type == TradeEventType.SENT
            || type == TradeEventType.ACCEPTED
            || type == TradeEventType.FILLED
            || type == TradeEventType.EXIT_SENT
            || type == TradeEventType.CLOSED)) return null;
    try {
      var quotes = stream.observedQuotes();
      return quotes.isEmpty() ? null : new Snapshot(clock.instant(), Map.copyOf(quotes));
    } catch (RuntimeException ignored) {
      log.debug("Execution observation unavailable");
      return null;
    }
  }

  /** Whether a quote has both sides, is not crossed and is at most five seconds old. */
  static boolean valid(ObservedQuote q, Instant at) {
    return q.bid() != null
        && q.ask() != null
        && q.bid().signum() > 0
        && q.ask().compareTo(q.bid()) >= 0
        && q.exchangeAt() != null
        && q.receivedAt() != null
        && !q.exchangeAt().isAfter(q.receivedAt())
        && !q.receivedAt().isAfter(at)
        && Duration.between(q.exchangeAt(), at).compareTo(Duration.ofSeconds(5)) <= 0;
  }

  /** Stores the snapshot in the background, after the event's transaction has committed. */
  void enqueue(long tradeId, TradeEventType type, Instant eventAt, Snapshot snapshot) {
    if (snapshot == null) return;
    Runnable submit =
        () -> {
          try {
            writer.execute(() -> {
              try {
                store(tradeId, type, eventAt, snapshot);
              } catch (RuntimeException ignored) {
                log.warn("Execution quote unavailable during persistence");
              }
            });
          } catch (RuntimeException ignored) {
            log.warn("Execution quote queue unavailable");
          }
        };
    try {
      if (TransactionSynchronizationManager.isSynchronizationActive()) {
        TransactionSynchronizationManager.registerSynchronization(
            new TransactionSynchronization() {
              @Override
              public void afterCommit() {
                submit.run();
              }
            });
      } else submit.run();
    } catch (RuntimeException ignored) {
      log.debug("Execution quote registration unavailable");
    }
  }

  // Reuse the existing immutable event. Do not change order SQL or attach an ambiguous event.
  private void store(long tradeId, TradeEventType type, Instant eventAt, Snapshot snapshot) {
    for (ObservedQuote q : snapshot.quotes().values()) {
      if (!valid(q, snapshot.at())) continue;
      int inserted =
          jdbc.sql(
                  """
                  INSERT INTO execution_quote(event_id,observed_at,received_at,exchange_at,source,bid,ask)
                  SELECT min(e.id),:observed,:received,:exchange,:source,:bid,:ask
                  FROM trade_event e JOIN trade t ON t.id=e.trade_id
                  WHERE e.trade_id=:trade AND e.event_type=:type AND e.at=:at
                    AND t.symbol=:symbol AND t.venue=:venue
                  HAVING count(*)=1
                  ON CONFLICT(event_id) DO NOTHING
                  """)
              .param("trade", tradeId)
              .param("type", type.name())
              .param("at", eventAt.atOffset(ZoneOffset.UTC))
              .param("symbol", q.symbol())
              .param("venue", q.venue().name())
              .param("observed", snapshot.at().atOffset(ZoneOffset.UTC))
              .param("received", q.receivedAt().atOffset(ZoneOffset.UTC))
              .param("exchange", q.exchangeAt().atOffset(ZoneOffset.UTC))
              .param("source", q.source())
              .param("bid", q.bid())
              .param("ask", q.ask())
              .update();
      if (inserted > 0) return;
    }
  }
}
