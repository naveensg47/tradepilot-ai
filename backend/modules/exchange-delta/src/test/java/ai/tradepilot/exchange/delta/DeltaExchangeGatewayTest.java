package ai.tradepilot.exchange.delta;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderFill;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeAuthException;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract tests for the Delta adapter against a WireMock server: request shape, signing, envelope
 * handling, paging, retries and error translation.
 */
class DeltaExchangeGatewayTest {

  @RegisterExtension
  static final WireMockExtension DELTA =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  private static final String SECRET = "test-secret";
  private static final String PRODUCT_JSON =
      """
      {"success":true,"result":{"id":27,"symbol":"BTCUSD","contract_type":"perpetual_futures",
       "tick_size":"0.5","contract_value":"0.001","state":"live","trading_status":"operational"}}
      """;

  private ExchangeGateway gateway;

  @BeforeEach
  void setUp() {
    var properties =
        new DeltaProperties(
            URI.create(DELTA.baseUrl()),
            "key-1234",
            SECRET,
            "TradePilotAI-test",
            Duration.ofSeconds(2),
            Duration.ofSeconds(2),
            3,
            Duration.ofMillis(1),
            100,
            "mark_price");
    Clock clock = Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC);
    var client =
        new DeltaRestClient(
            DeltaHttpPolicies.restClient(properties),
            new DeltaSigner(properties.credentials(), clock),
            JsonMapper.builder().build(),
            DeltaHttpPolicies.rateLimiter(properties),
            DeltaHttpPolicies.retry(properties));
    gateway = new DeltaExchangeGateway(client, properties);
  }

  @Test
  void loadsAndCachesInstrument() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));

    var first = gateway.getInstrument("BTCUSD");
    var second = gateway.getInstrument("BTCUSD");

    assertThat(first.exchangeId()).isEqualTo(27L);
    assertThat(first.tickSize()).isEqualByComparingTo("0.5");
    assertThat(first.tradable()).isTrue();
    assertThat(second).isSameAs(first);
    DELTA.verify(1, getRequestedFor(urlPathEqualTo("/v2/products/BTCUSD")));
  }

  @Test
  void publicCallsSendUserAgentAndNoSignature() {
    DELTA.stubFor(
        get("/v2/tickers/BTCUSD")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":{"symbol":"BTCUSD","close":96200.5,"mark_price":"96210",
                     "volume":1234,"timestamp":1725865012000000,
                     "quotes":{"best_bid":"96200","best_ask":"96201"}}}
                    """)));

    Ticker ticker = gateway.getTicker("BTCUSD");

    assertThat(ticker.lastPrice()).isEqualByComparingTo("96200.5");
    assertThat(ticker.bestAsk()).isEqualByComparingTo("96201");
    assertThat(ticker.timestamp()).isEqualTo(Instant.ofEpochSecond(1725865012L));
    LoggedRequest request = DELTA.getAllServeEvents().getFirst().getRequest();
    assertThat(request.getHeader("User-Agent")).isEqualTo("TradePilotAI-test");
    assertThat(request.containsHeader("signature")).isFalse();
  }

  @Test
  void pagesCandlesAndReturnsThemSortedAndInRange() {
    Instant from = Instant.parse("2026-01-01T00:00:00Z");
    Instant to = from.plus(Duration.ofHours(2001));
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/history/candles"))
            .withQueryParam("start", equalTo(Long.toString(from.getEpochSecond())))
            .willReturn(okJson(candlesJson(from.plusSeconds(3600), from))));
    Instant secondPage = from.plus(Duration.ofHours(2000));
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/history/candles"))
            .withQueryParam("start", equalTo(Long.toString(secondPage.getEpochSecond())))
            .willReturn(okJson(candlesJson(secondPage, to))));

    List<Candle> candles = gateway.getCandles("BTCUSD", Timeframe.H1, from, to);

    assertThat(candles)
        .extracting(Candle::openTime)
        .containsExactly(from, from.plusSeconds(3600), secondPage);
    DELTA.verify(
        2,
        getRequestedFor(urlPathEqualTo("/v2/history/candles"))
            .withQueryParam("resolution", equalTo("1h"))
            .withQueryParam("symbol", equalTo("BTCUSD")));
  }

  @Test
  void placesSignedBracketOrder() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        post("/v2/orders")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":{"id":9001,"client_order_id":"sig-1-entry",
                     "product_symbol":"BTCUSD","side":"buy","order_type":"limit_order","size":2,
                     "unfilled_size":2,"limit_price":"90000","state":"open",
                     "created_at":"1725865012000000"}}
                    """)));

    ExchangeOrder order =
        gateway.placeOrder(
            new OrderRequest(
                "BTCUSD",
                OrderSide.BUY,
                OrderType.LIMIT,
                2,
                new BigDecimal("90000"),
                "sig-1-entry",
                new BigDecimal("89000"),
                new BigDecimal("92000"),
                false));

    assertThat(order.exchangeOrderId()).isEqualTo(9001L);
    assertThat(order.state()).isEqualTo(OrderState.OPEN);
    DELTA.verify(
        postRequestedFor(urlPathEqualTo("/v2/orders"))
            .withHeader("api-key", equalTo("key-1234"))
            .withHeader("timestamp", equalTo("1700000000"))
            .withRequestBody(
                equalToJson(
                    """
                    {"product_id":27,"product_symbol":"BTCUSD","size":2,"side":"buy",
                     "order_type":"limit_order","limit_price":"90000","client_order_id":"sig-1-entry",
                     "time_in_force":"gtc","bracket_stop_loss_price":"89000",
                     "bracket_take_profit_price":"92000","bracket_stop_trigger_method":"mark_price"}
                    """)));
    LoggedRequest sent = DELTA.findAll(postRequestedFor(urlPathEqualTo("/v2/orders"))).getFirst();
    String expectedSignature =
        DeltaSigner.hmacSha256Hex(SECRET, "POST1700000000/v2/orders" + sent.getBodyAsString());
    assertThat(sent.getHeader("signature")).isEqualTo(expectedSignature);
  }

  @Test
  void orderPlacementIsNeverRetried() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(post("/v2/orders").willReturn(aResponse().withStatus(503)));

    assertThatThrownBy(() -> gateway.placeOrder(marketOrder())).hasMessageContaining("HTTP 503");
    DELTA.verify(1, postRequestedFor(urlPathEqualTo("/v2/orders")));
  }

  @Test
  void cancelSendsIdAndProductId() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        delete("/v2/orders")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":{"id":9001,"product_symbol":"BTCUSD","side":"buy",
                     "order_type":"limit_order","size":2,"unfilled_size":2,"state":"cancelled"}}
                    """)));

    ExchangeOrder order = gateway.cancelOrder("BTCUSD", 9001L);

    assertThat(order.state()).isEqualTo(OrderState.CANCELLED);
    DELTA.verify(
        deleteRequestedFor(urlPathEqualTo("/v2/orders"))
            .withRequestBody(equalToJson("{\"id\":9001,\"product_id\":27}")));
  }

  @Test
  void editStopSendsIdProductIdAndPlainStopPrice() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        put("/v2/orders")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":{"id":9002,"product_symbol":"BTCUSD","side":"sell",
                     "order_type":"market_order","size":2,"unfilled_size":2,"state":"pending",
                     "stop_order_type":"stop_loss_order"}}
                    """)));

    ExchangeOrder order = gateway.editStopPrice("BTCUSD", 9002L, new BigDecimal("60100.50"));

    assertThat(order.exchangeOrderId()).isEqualTo(9002L);
    DELTA.verify(
        putRequestedFor(urlPathEqualTo("/v2/orders"))
            .withHeader("api-key", equalTo("key-1234"))
            .withRequestBody(
                equalToJson("{\"id\":9002,\"product_id\":27,\"stop_price\":\"60100.5\"}")));
  }

  /** ADR-0155: a stop on its own waits for its trigger and can only reduce. */
  @Test
  void aStopOnItsOwnIsAReduceOnlyMarketOrder() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        post("/v2/orders")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":{"id":9003,"client_order_id":"tps-7-1",
                     "product_symbol":"BTCUSD","side":"sell","order_type":"market_order","size":2,
                     "unfilled_size":2,"state":"pending","reduce_only":true,
                     "stop_order_type":"stop_loss_order"}}
                    """)));

    ExchangeOrder order =
        gateway.placeStopLoss("BTCUSD", OrderSide.SELL, 2, new BigDecimal("60100.50"), "tps-7-1");

    assertThat(order.isStopLoss()).isTrue();
    assertThat(order.state()).isEqualTo(OrderState.PENDING);
    DELTA.verify(
        postRequestedFor(urlPathEqualTo("/v2/orders"))
            .withHeader("api-key", equalTo("key-1234"))
            .withRequestBody(
                equalToJson(
                    """
                    {"product_id":27,"product_symbol":"BTCUSD","size":2,"side":"sell",
                     "order_type":"market_order","client_order_id":"tps-7-1","reduce_only":true,
                     "stop_order_type":"stop_loss_order","stop_price":"60100.5",
                     "stop_trigger_method":"mark_price"}
                    """)));
  }

  @Test
  void missingPositionListDoesNotMeanFlat() {
    DELTA.stubFor(get("/v2/positions/margined").willReturn(okJson("{\"success\":true}")));
    assertThatThrownBy(gateway::getPositions).isInstanceOf(ExchangeException.class);
  }

  @Test
  void missingOrderListDoesNotMeanNoStops() {
    DELTA.stubFor(get("/v2/orders").willReturn(okJson("{\"success\":true,\"result\":null}")));
    assertThatThrownBy(gateway::getOpenOrders).isInstanceOf(ExchangeException.class);
  }

  @Test
  void missingAccountHistoryIsNotAnEmptyPage() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/orders/history")).willReturn(okJson("{\"success\":true}")));
    DELTA.stubFor(get(urlPathEqualTo("/v2/fills")).willReturn(okJson("{\"success\":true}")));
    Instant from = Instant.ofEpochSecond(1_700_000_000L);
    assertThatThrownBy(() -> gateway.getOrderHistory("BTCUSD", from))
        .isInstanceOf(ExchangeException.class);
    assertThatThrownBy(() -> gateway.getFills("BTCUSD", from, from.plusSeconds(60)))
        .isInstanceOf(ExchangeException.class);
  }

  @Test
  void explicitEmptyAccountListsRemainValid() {
    DELTA.stubFor(
        get("/v2/positions/margined").willReturn(okJson("{\"success\":true,\"result\":[]}")));
    DELTA.stubFor(get("/v2/orders").willReturn(okJson("{\"success\":true,\"result\":[]}")));
    assertThat(gateway.getPositions()).isEmpty();
    assertThat(gateway.getOpenOrders()).isEmpty();
  }

  @Test
  void listsActiveOrdersWithASignedCall() {
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/orders"))
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":[{"id":11,"product_symbol":"BTCUSD","side":"sell",
                     "order_type":"stop_market_order","size":3,"unfilled_size":3,"state":"pending"}]}
                    """)));

    List<ExchangeOrder> orders = gateway.getOpenOrders();

    assertThat(orders)
        .singleElement()
        .satisfies(o -> {
          assertThat(o.exchangeOrderId()).isEqualTo(11L);
          assertThat(o.state()).isEqualTo(OrderState.PENDING);
        });
    LoggedRequest request = DELTA.getAllServeEvents().getFirst().getRequest();
    assertThat(request.getUrl()).isEqualTo("/v2/orders");
    assertThat(request.containsHeader("signature")).isTrue();
  }

  /** One odd order must not hide the others: without the list the app cannot see its stops. */
  @Test
  void anOrderWithoutSizesDoesNotMakeTheListUnreadable() {
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/orders"))
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":[
                     {"id":11,"product_symbol":"BTCUSD","side":"sell","size":null,
                      "unfilled_size":null,"state":"pending","stop_order_type":"stop_loss_order"},
                     {"id":12,"product_symbol":"BTCUSD","side":"sell","size":3,"state":"pending",
                      "stop_order_type":"stop_loss_order"},
                     {"id":13,"product_symbol":"BTCUSD","side":"buy","size":3,"unfilled_size":2,
                      "state":"open"}]}
                    """)));

    List<ExchangeOrder> orders = gateway.getOpenOrders();

    assertThat(orders).extracting(ExchangeOrder::size).containsExactly(0L, 3L, 3L);
    assertThat(orders).extracting(ExchangeOrder::unfilledSize).containsExactly(0L, 0L, 2L);
    assertThat(orders).extracting(ExchangeOrder::workingSize).containsExactly(0L, 3L, 2L);
  }

  @Test
  void listsSignedPositions() {
    DELTA.stubFor(
        get("/v2/positions/margined")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":[
                      {"product_id":27,"product_symbol":"BTCUSD","size":-4,"entry_price":"96000"},
                      {"product_id":99,"product_symbol":"XAUTUSD","size":0,"entry_price":null}]}
                    """)));

    var positions = gateway.getPositions();

    assertThat(positions).hasSize(2);
    assertThat(positions.getFirst().size()).isEqualTo(-4L);
    assertThat(positions.getFirst().closingSide()).isEqualTo(OrderSide.BUY);
    assertThat(positions.get(1).isOpen()).isFalse();
  }

  @Test
  void aFailedLookupIsNotProofThatAnOrderIsMissing() {
    DELTA.stubFor(
        get("/v2/orders/client_order_id/tp-42")
            .willReturn(
                okJson("{\"success\":false,\"error\":{\"code\":\"service_unavailable\"}}")));

    assertThatThrownBy(() -> gateway.findOrder("tp-42"))
        .isInstanceOf(ExchangeRejectedException.class);
  }

  @Test
  void aLookupWithAnUnreadableAnswerIsInconclusive() {
    DELTA.stubFor(
        get("/v2/orders/client_order_id/tp-43")
            .willReturn(aResponse().withStatus(404).withBody("<html>gateway</html>")));

    assertThatThrownBy(() -> gateway.findOrder("tp-43"))
        .isInstanceOf(ExchangeRejectedException.class);
  }

  @Test
  void anUnfamiliarRefusalCountsAsUnknownSoAMissingStopCanBePutBack() {
    DELTA.stubFor(
        get("/v2/orders/client_order_id/tps-7-1")
            .willReturn(
                aResponse()
                    .withStatus(400)
                    .withBody(
                        "{\"success\":false,\"error\":{\"code\":\"open_order_not_found\"}}")));

    assertThat(gateway.findOrder("tps-7-1")).isEmpty();
  }

  @Test
  void findsOrderByClientIdAndTreatsUnknownAsEmpty() {
    DELTA.stubFor(
        get("/v2/orders/client_order_id/tp42-abc")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":{"id":7,"client_order_id":"tp42-abc",
                     "product_symbol":"BTCUSD","side":"buy","order_type":"limit_order","size":2,
                     "unfilled_size":0,"state":"closed","average_fill_price":"96010.5"}}
                    """)));
    DELTA.stubFor(
        get("/v2/orders/client_order_id/missing")
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withBody("{\"success\":false,\"error\":{\"code\":\"not_found\"}}")));

    var found = gateway.findOrder("tp42-abc");

    assertThat(found)
        .hasValueSatisfying(o -> {
          assertThat(o.state()).isEqualTo(OrderState.FILLED);
          assertThat(o.averageFillPrice()).isEqualByComparingTo("96010.5");
        });
    assertThat(gateway.findOrder("missing")).isEmpty();
    assertThatThrownBy(() -> gateway.findOrder("../orders"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void readsOrderHistoryWithPlainDigitQuery() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/orders/history"))
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":[{"id":12,"product_symbol":"BTCUSD","side":"sell",
                     "order_type":"market_order","size":2,"unfilled_size":0,"state":"closed",
                     "reduce_only":true,"stop_order_type":"stop_loss_order",
                     "average_fill_price":"95000","paid_commission":"0.11"}]}
                    """)));

    var orders = gateway.getOrderHistory("BTCUSD", Instant.ofEpochSecond(1_700_000_000L));

    assertThat(orders).singleElement().satisfies(o -> assertThat(o.isStopLoss()).isTrue());
    LoggedRequest request =
        DELTA.getAllServeEvents().stream()
            .map(e -> e.getRequest())
            .filter(r -> r.getUrl().startsWith("/v2/orders/history"))
            .findFirst()
            .orElseThrow();
    assertThat(request.getUrl())
        .isEqualTo("/v2/orders/history?product_ids=27&start_time=1700000000000000&page_size=50");
    assertThat(request.containsHeader("signature")).isTrue();
  }

  /** ADR-0154: fills of a closed trade's time, order id sent as text. */
  @Test
  void readsFillsBetweenTwoMoments() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/fills"))
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":[{"id":5,"order_id":"12","product_symbol":"BTCUSD",
                     "side":"sell","size":2,"price":"95000","role":"taker","commission":"0.11",
                     "created_at":"1700000100000000"}]}
                    """)));

    var fills =
        gateway.getFills(
            "BTCUSD", Instant.ofEpochSecond(1_700_000_000L), Instant.ofEpochSecond(1_700_000_200L));

    assertThat(fills)
        .containsExactly(
            new OrderFill(
                12,
                "BTCUSD",
                OrderSide.SELL,
                2,
                new BigDecimal("95000"),
                Instant.ofEpochSecond(1_700_000_100L)));
    assertThat(DELTA.getAllServeEvents())
        .anyMatch(e ->
            e.getRequest()
                .getUrl()
                .equals(
                    "/v2/fills?product_ids=27&start_time=1700000000000000"
                        + "&end_time=1700000200000000&page_size=50"));
  }

  /** A full page may hide rows, so it is an error and never a part of the truth. */
  @Test
  void aFullPageOfFillsIsRefused() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    String row = "{\"order_id\":\"12\",\"product_symbol\":\"BTCUSD\",\"side\":\"sell\",\"size\":1}";
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/fills"))
            .willReturn(
                okJson(
                    "{\"success\":true,\"result\":["
                        + String.join(",", Collections.nCopies(50, row))
                        + "]}")));

    assertThatThrownBy(() -> gateway.getFills("BTCUSD", Instant.EPOCH, Instant.now()))
        .isInstanceOfSatisfying(
            ExchangeException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ExchangeGateway.TOO_MANY_ROWS));
  }

  @Test
  void readsTheBalanceOfOneAsset() {
    DELTA.stubFor(
        get("/v2/wallet/balances")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":[
                      {"asset_symbol":"BTC","balance":"0.1","available_balance":"0.1"},
                      {"asset_symbol":"USD","balance":"5000.25","available_balance":"4800"}]}
                    """)));

    assertThat(gateway.getBalance("USD")).isEqualByComparingTo("5000.25");
    assertThatThrownBy(() -> gateway.getBalance("INR")).hasMessageContaining("No INR balance");
  }

  @Test
  void setsLeverageForTheProduct() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        post("/v2/products/27/orders/leverage")
            .willReturn(okJson("{\"success\":true,\"result\":{\"leverage\":\"5\"}}")));

    gateway.setLeverage("BTCUSD", new BigDecimal("5.0"));

    DELTA.verify(
        postRequestedFor(urlPathEqualTo("/v2/products/27/orders/leverage"))
            .withRequestBody(equalToJson("{\"leverage\":\"5\"}")));
  }

  @Test
  void knowsTestnetAndKeyState() {
    assertThat(gateway.tradingConfigured()).isTrue();
    assertThat(gateway.isTestnet()).isFalse();
  }

  @Test
  void retriesIdempotentCallAfterRateLimit() {
    DELTA.stubFor(
        get("/v2/tickers/BTCUSD")
            .inScenario("throttle")
            .whenScenarioStateIs(Scenario.STARTED)
            .willReturn(aResponse().withStatus(429).withHeader("X-RATE-LIMIT-RESET", "5"))
            .willSetStateTo("open"));
    DELTA.stubFor(
        get("/v2/tickers/BTCUSD")
            .inScenario("throttle")
            .whenScenarioStateIs("open")
            .willReturn(
                okJson("{\"success\":true,\"result\":{\"symbol\":\"BTCUSD\",\"close\":1}}")));

    assertThat(gateway.getTicker("BTCUSD").lastPrice()).isEqualByComparingTo("1");
    DELTA.verify(2, getRequestedFor(urlPathEqualTo("/v2/tickers/BTCUSD")));
  }

  @Test
  void translatesAuthAndRejectionErrors() {
    DELTA.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT_JSON)));
    DELTA.stubFor(
        post("/v2/orders")
            .willReturn(
                aResponse()
                    .withStatus(400)
                    .withBody("{\"success\":false,\"error\":{\"code\":\"insufficient_margin\"}}")));
    assertThatThrownBy(() -> gateway.placeOrder(marketOrder()))
        .isInstanceOfSatisfying(
            ExchangeRejectedException.class,
            e -> assertThat(e.errorCode()).isEqualTo("insufficient_margin"));

    DELTA.stubFor(
        delete("/v2/orders")
            .willReturn(
                aResponse()
                    .withStatus(401)
                    .withBody("{\"error\":\"SignatureExpired\",\"message\":\"expired\"}")));
    assertThatThrownBy(() -> gateway.cancelOrder("BTCUSD", 1L))
        .isInstanceOfSatisfying(
            ExchangeAuthException.class,
            e -> assertThat(e.errorCode()).isEqualTo("SignatureExpired"));
    DELTA.verify(1, deleteRequestedFor(urlPathEqualTo("/v2/orders")));
  }

  @Test
  void rejectsSymbolsThatCouldAlterThePath() {
    assertThatThrownBy(() -> gateway.getTicker("../v2/orders"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static OrderRequest marketOrder() {
    return new OrderRequest(
        "BTCUSD", OrderSide.SELL, OrderType.MARKET, 1, null, "sig-2", null, null, false);
  }

  /** Builds a candle page in the given (possibly unsorted) order. */
  private static String candlesJson(Instant... openTimes) {
    StringBuilder json = new StringBuilder("{\"success\":true,\"result\":[");
    for (int i = 0; i < openTimes.length; i++) {
      json.append(i == 0 ? "" : ",")
          .append(
              "{\"time\":%d,\"open\":100,\"high\":110,\"low\":90,\"close\":105,\"volume\":7}"
                  .formatted(openTimes[i].getEpochSecond()));
    }
    return json.append("]}").toString();
  }
}
