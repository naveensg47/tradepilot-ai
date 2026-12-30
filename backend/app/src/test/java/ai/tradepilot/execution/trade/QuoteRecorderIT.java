package ai.tradepilot.execution.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.app.PostgresTestContainer;
import ai.tradepilot.app.TradePilotApplication;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.MarketDataStream;
import ai.tradepilot.common.exchange.ObservedQuote;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Stores a quote through the real database driver (ADR-0187). The recorder swallows every storage
 * error on purpose, so a statement the driver refuses would otherwise leave the table empty for
 * good without anyone noticing.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = TradePilotApplication.class)
@Import(PostgresTestContainer.class)
class QuoteRecorderIT {

  @Autowired private JdbcClient jdbc;

  @Test
  void storesTheQuoteOfItsOwnTradeEvent() throws InterruptedException {
    // Nanoseconds on purpose: the event and the lookup must round to the same microsecond.
    Instant now = Instant.now().minusSeconds(60).plusNanos(1);
    long trade = seedTrade(now);
    assertThat(record(trade, now, ExchangeVenue.LIVE)).as("another venue's quote").isZero();
    assertThat(record(trade, now, ExchangeVenue.TESTNET)).isOne();
    assertThat(
            jdbc.sql("SELECT ask - bid FROM execution_quote WHERE source = 'BOOK'")
                .query(BigDecimal.class)
                .single())
        .isEqualByComparingTo("1.5");
  }

  /** Records one quote for the event and returns how many quotes the trade has afterwards. */
  @SuppressWarnings("unchecked")
  private int record(long trade, Instant now, ExchangeVenue venue) throws InterruptedException {
    MarketDataStream stream = mock(MarketDataStream.class);
    when(stream.observedQuotes())
        .thenReturn(
            Map.of(
                "BTCUSD",
                new ObservedQuote(
                    venue,
                    "BTCUSD",
                    "BOOK",
                    new BigDecimal("95999.5"),
                    new BigDecimal("96001"),
                    now.minusMillis(80),
                    now.minusMillis(20))));
    ObjectProvider<MarketDataStream> provider = mock(ObjectProvider.class);
    when(provider.getIfUnique()).thenReturn(stream);
    var recorder = new QuoteRecorder(provider, jdbc, Clock.fixed(now, ZoneOffset.UTC));
    recorder.afterSingletonsInstantiated();
    recorder.enqueue(trade, TradeEventType.SENT, now, recorder.snapshot(TradeEventType.SENT));
    recorder.close();
    var writer = (ExecutorService) ReflectionTestUtils.getField(recorder, "writer");
    assertThat(writer.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
    return jdbc.sql(
            "SELECT count(*) FROM execution_quote q JOIN trade_event e ON e.id = q.event_id"
                + " WHERE e.trade_id = :trade")
        .param("trade", trade)
        .query(Integer.class)
        .single();
  }

  /** One testnet trade with a SENT event, and the rows it needs. */
  private long seedTrade(Instant now) {
    UUID user = UUID.randomUUID();
    var at = now.atOffset(ZoneOffset.UTC);
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:user, :email, 'x', 'USER', 'ACTIVE', :at)")
        .param("user", user)
        .param("email", user + "@example.com")
        .param("at", at)
        .update();
    long decision =
        jdbc.sql(
                "INSERT INTO analysis_run (symbol, timeframe, candle_open_time, decided_at,"
                    + " close_price, outcome, skip_reason)"
                    + " VALUES ('BTCUSD', '5m', :at, :at, 96000, 'SKIPPED', 'TEST') RETURNING id")
            .param("at", at)
            .query(Long.class)
            .single();
    long check =
        jdbc.sql(
                "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                    + " allowed_risk_pct, checked_at, trading_mode)"
                    + " VALUES (:decision, :user, true, 'ACTIVE', '[]', 0.5, :at, 'EXCHANGE')"
                    + " RETURNING id")
            .param("decision", decision)
            .param("user", user)
            .param("at", at)
            .query(Long.class)
            .single();
    long trade =
        jdbc.sql(
                "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction,"
                    + " status, client_order_id, contracts, planned_entry, stop_price,"
                    + " take_profit_price, risk_pct, entry_expires_at, created_at, updated_at)"
                    + " VALUES (:check, :decision, :user, 'BTCUSD', 'LONG', 'REJECTED', :client, 0,"
                    + " 96000, 95000, 99000, 0.5, :at, :at, :at) RETURNING id")
            .param("check", check)
            .param("decision", decision)
            .param("user", user)
            .param("client", "quote-" + check)
            .param("at", at)
            .query(Long.class)
            .single();
    jdbc.sql(
            "INSERT INTO trade_event (trade_id, event_type, detail, at)"
                + " VALUES (:trade, 'SENT', 'test', :at)")
        .param("trade", trade)
        .param("at", at)
        .update();
    return trade;
  }
}
