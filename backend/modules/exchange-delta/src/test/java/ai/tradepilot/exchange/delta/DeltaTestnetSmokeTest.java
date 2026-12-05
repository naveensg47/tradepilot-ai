package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

/**
 * End-to-end check against the real Delta India testnet. Skipped unless {@code DELTA_API_KEY} and
 * {@code DELTA_API_SECRET} are set, so CI never touches the exchange.
 *
 * <p>Places a BUY limit order 30% below the mark price (so it cannot fill), then cancels it. Run
 * locally with {@code ./gradlew :modules:exchange-delta:testnetSmoke}.
 */
@Tag("testnet")
@EnabledIfEnvironmentVariable(named = "DELTA_API_KEY", matches = ".+")
class DeltaTestnetSmokeTest {

  @Test
  void readsMarketDataAndPlacesThenCancelsAnOrder() {
    var properties =
        new DeltaProperties(
            URI.create(
                System.getenv()
                    .getOrDefault("DELTA_BASE_URL", "https://cdn-ind.testnet.deltaex.org")),
            System.getenv("DELTA_API_KEY"),
            System.getenv("DELTA_API_SECRET"),
            "TradePilotAI/0.1",
            Duration.ofSeconds(5),
            Duration.ofSeconds(10),
            3,
            Duration.ofMillis(500),
            5,
            "mark_price");
    var client =
        new DeltaRestClient(
            DeltaExchangeConfiguration.restClient(properties),
            new DeltaSigner(properties.credentials(), Clock.systemUTC()),
            JsonMapper.builder().build(),
            DeltaExchangeConfiguration.rateLimiter(properties),
            DeltaExchangeConfiguration.retry(properties));
    var gateway = new DeltaExchangeGateway(client, properties);

    Instrument btc = gateway.getInstrument("BTCUSD");
    Ticker ticker = gateway.getTicker("BTCUSD");
    Instant now = Instant.now();
    var candles = gateway.getCandles("BTCUSD", Timeframe.H1, now.minus(Duration.ofDays(2)), now);
    assertThat(btc.tradable()).isTrue();
    assertThat(ticker.markPrice()).isPositive();
    assertThat(candles).isNotEmpty();

    BigDecimal farPrice =
        ticker
            .markPrice()
            .multiply(new BigDecimal("0.70"))
            .divide(btc.tickSize(), 0, RoundingMode.DOWN)
            .multiply(btc.tickSize());
    String clientOrderId = "smoke-" + now.getEpochSecond();
    ExchangeOrder placed =
        gateway.placeOrder(
            new OrderRequest(
                "BTCUSD",
                OrderSide.BUY,
                OrderType.LIMIT,
                1,
                farPrice,
                clientOrderId,
                null,
                null,
                false));
    ExchangeOrder cancelled = gateway.cancelOrder("BTCUSD", placed.exchangeOrderId());

    assertThat(placed.clientOrderId()).isEqualTo(clientOrderId);
    assertThat(cancelled.state()).isEqualTo(OrderState.CANCELLED);
  }
}
