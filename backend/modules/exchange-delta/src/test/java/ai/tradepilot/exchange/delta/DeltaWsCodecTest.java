package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Ticker;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for {@link DeltaWsCodec}: every message shape, no network. */
class DeltaWsCodecTest {

  private final JsonMapper jsonMapper = JsonMapper.builder().build();
  private final DeltaWsCodec codec = new DeltaWsCodec(jsonMapper);

  @Test
  void buildsSubscribeAndHeartbeatMessages() {
    assertThat(jsonMapper.readTree(codec.enableHeartbeat()))
        .isEqualTo(jsonMapper.readTree("{\"type\":\"enable_heartbeat\"}"));
    assertThat(jsonMapper.readTree(codec.subscribe("ob_l1", List.of("BTCUSD", "XAUTUSD"))))
        .isEqualTo(
            jsonMapper.readTree(
                """
                {"type":"subscribe","payload":{"channels":[
                  {"name":"ob_l1","symbols":["BTCUSD","XAUTUSD"]}]}}
                """));
  }

  @Test
  void decodesTickerWithStringPricesAndMicrosecondTimestamp() {
    DeltaWsMessage message =
        codec.decode(
            """
            {"type":"v2/ticker","symbol":"BTCUSD","product_id":27,"close":"67000.5",
             "mark_price":"67001.25","volume":"1520","timestamp":1733400000123456,
             "quotes":{"best_bid":"67000","best_ask":"67001","bid_size":"10"}}
            """);

    assertThat(message).isInstanceOf(DeltaWsMessage.TickerUpdate.class);
    Ticker ticker = ((DeltaWsMessage.TickerUpdate) message).ticker();
    assertThat(ticker.symbol()).isEqualTo("BTCUSD");
    assertThat(ticker.lastPrice()).isEqualByComparingTo("67000.5");
    assertThat(ticker.markPrice()).isEqualByComparingTo("67001.25");
    assertThat(ticker.bestBid()).isEqualByComparingTo("67000");
    assertThat(ticker.bestAsk()).isEqualByComparingTo("67001");
    assertThat(ticker.volume24h()).isEqualByComparingTo(new BigDecimal("1520"));
    assertThat(ticker.timestamp()).isEqualTo(Instant.parse("2024-12-05T12:00:00.123456Z"));
  }

  @Test
  void decodesTickerWithNumericPricesAndNoQuotes() {
    DeltaWsMessage message =
        codec.decode(
            "{\"type\":\"v2/ticker\",\"symbol\":\"XAUTUSD\",\"close\":3650.1,\"mark_price\":3650}");

    Ticker ticker = ((DeltaWsMessage.TickerUpdate) message).ticker();
    assertThat(ticker.lastPrice()).isEqualByComparingTo("3650.1");
    assertThat(ticker.bestBid()).isNull();
    assertThat(ticker.timestamp()).isNull();
  }

  @Test
  void decodesTopOfBook() {
    DeltaWsMessage message =
        codec.decode(
            """
            {"type":"l1_orderbook","symbol":"BTCUSD","product_id":27,"best_bid":"67000.5",
             "bid_qty":"772","best_ask":"67001","ask_qty":"839",
             "last_sequence_no":1733400000123000,"timestamp":1733400000123456}
            """);

    assertThat(message)
        .isEqualTo(
            new DeltaWsMessage.TopOfBook(
                "BTCUSD",
                new BigDecimal("67000.5"),
                new BigDecimal("67001"),
                Instant.parse("2024-12-05T12:00:00.123456Z")));
  }

  @Test
  void acceptsCurrentChannelNamesAsWellAsLegacyOnes() {
    assertThat(
            codec.decode(
                "{\"type\":\"ticker\",\"symbol\":\"BTCUSD\",\"close\":\"1\",\"mark_price\":\"1\"}"))
        .isInstanceOf(DeltaWsMessage.TickerUpdate.class);
    assertThat(
            codec.decode(
                "{\"type\":\"ob_l1\",\"symbol\":\"BTCUSD\",\"best_bid\":\"1\",\"best_ask\":\"2\"}"))
        .isInstanceOf(DeltaWsMessage.TopOfBook.class);
    assertThat(codec.decode("{\"type\":\"trades\",\"symbol\":\"BTCUSD\",\"price\":\"1\"}"))
        .isInstanceOf(DeltaWsMessage.Trade.class);
  }

  @Test
  void takesTheBestBidAndAskFromAnL2OrderBookSnapshot() {
    DeltaWsMessage message =
        codec.decode(
            """
            {"type":"l2_orderbook","symbol":"BTCUSD","timestamp":1733400000123456,
             "buy":[{"limit_price":"67000.5","size":10,"depth":"10"},{"limit_price":"67000","size":5}],
             "sell":[{"limit_price":"67001","size":7}],"last_sequence_no":1}
            """);

    assertThat(message)
        .isEqualTo(
            new DeltaWsMessage.TopOfBook(
                "BTCUSD",
                new BigDecimal("67000.5"),
                new BigDecimal("67001"),
                Instant.parse("2024-12-05T12:00:00.123456Z")));
    var pairs =
        (DeltaWsMessage.TopOfBook)
            codec.decode(
                "{\"type\":\"l2_orderbook\",\"symbol\":\"BTCUSD\",\"bids\":[[\"1\",\"2\"]],\"asks\":[[\"3\",\"4\"]]}");
    assertThat(pairs.bestBid()).isEqualByComparingTo("1");
    assertThat(pairs.bestAsk()).isEqualByComparingTo("3");
  }

  @Test
  void decodesMarkPriceWithQuotesAsSeenOnTheIndiaTestnet() {
    DeltaWsMessage message =
        codec.decode(
            """
            {"timestamp":1796828738494233,"type":"mark_price","symbol":"MARK:BTCUSD","delta":null,
             "price":"50542.98857294","bid_qty":"19801","best_bid_mm":"50545.5",
             "best_bid":"50545.5","best_ask_mm":"50546","best_ask":"50546","ask_qty":"100"}
            """);

    var mark = (DeltaWsMessage.MarkPrice) message;
    assertThat(mark.symbol()).isEqualTo("BTCUSD");
    assertThat(mark.markPrice()).isEqualByComparingTo("50542.98857294");
    assertThat(mark.bestBid()).isEqualByComparingTo("50545.5");
    assertThat(mark.bestAsk()).isEqualByComparingTo("50546");
    assertThat(mark.timestamp()).isNotNull();
  }

  @Test
  void prefixesMarkPriceSymbols() {
    assertThat(jsonMapper.readTree(codec.subscribe("mark_price", List.of("BTCUSD", "XAUTUSD"))))
        .isEqualTo(
            jsonMapper.readTree(
                """
                {"type":"subscribe","payload":{"channels":[
                  {"name":"mark_price","symbols":["MARK:BTCUSD","MARK:XAUTUSD"]}]}}
                """));
  }

  @Test
  void buildsOneSubscribeForSeveralKnownChannels() {
    assertThat(
            jsonMapper.readTree(
                codec.subscribe(List.of("v2/ticker", "all_trades"), List.of("BTCUSD"))))
        .isEqualTo(
            jsonMapper.readTree(
                """
                {"type":"subscribe","payload":{"channels":[
                  {"name":"v2/ticker","symbols":["BTCUSD"]},
                  {"name":"all_trades","symbols":["BTCUSD"]}]}}
                """));
  }

  @Test
  void decodesTopOfBookWithEmptySide() {
    DeltaWsMessage message =
        codec.decode("{\"type\":\"l1_orderbook\",\"symbol\":\"XAUTUSD\",\"best_ask\":3650.5}");

    var book = (DeltaWsMessage.TopOfBook) message;
    assertThat(book.bestBid()).isNull();
    assertThat(book.bestAsk()).isEqualByComparingTo("3650.5");
    assertThat(book.timestamp()).isNull();
  }

  @Test
  void decodesTrade() {
    DeltaWsMessage message =
        codec.decode(
            """
            {"type":"all_trades","symbol":"BTCUSD","price":"67002.5","size":100,
             "buyer_role":"taker","seller_role":"maker","timestamp":1733400000500000}
            """);

    assertThat(message)
        .isEqualTo(
            new DeltaWsMessage.Trade(
                "BTCUSD", new BigDecimal("67002.5"), Instant.parse("2024-12-05T12:00:00.5Z")));
  }

  @Test
  void ignoresIncompleteFastUpdatesAndTradeSnapshot() {
    assertThat(codec.decode("{\"type\":\"l1_orderbook\",\"best_bid\":\"1\"}"))
        .isInstanceOf(DeltaWsMessage.Ignored.class);
    assertThat(codec.decode("{\"type\":\"all_trades\",\"symbol\":\"BTCUSD\",\"price\":\"x\"}"))
        .isInstanceOf(DeltaWsMessage.Ignored.class);
    assertThat(
            codec.decode("{\"type\":\"all_trades_snapshot\",\"symbol\":\"BTCUSD\",\"trades\":[]}"))
        .isEqualTo(new DeltaWsMessage.Ignored("all_trades_snapshot"));
  }

  @Test
  void decodesControlMessages() {
    assertThat(codec.decode("{\"type\":\"heartbeat\"}"))
        .isInstanceOf(DeltaWsMessage.Heartbeat.class);
    assertThat(
            codec.decode(
                "{\"type\":\"subscriptions\",\"channels\":[{\"name\":\"v2/ticker\",\"symbols\":[\"BTCUSD\"]}]}"))
        .isEqualTo(new DeltaWsMessage.Subscribed(List.of("v2/ticker"), List.of()));
    assertThat(
            codec.decode(
                "{\"type\":\"subscriptions\",\"channels\":[{\"name\":\"v2/ticker\"},{\"name\":\"l1_orderbook\",\"error\":\"subscription forbidden on this invalid channel\"}]}"))
        .isEqualTo(new DeltaWsMessage.Subscribed(List.of("v2/ticker"), List.of("l1_orderbook")));
    assertThat(
            codec.decode(
                "{\"message\":\"Subscription forbidden: Invalid channel array\",\"type\":\"error\"}"))
        .isEqualTo(new DeltaWsMessage.ServerError("Subscription forbidden: Invalid channel array"));
  }

  @Test
  void neverThrowsOnUnexpectedInput() {
    assertThat(codec.decode("not json")).isEqualTo(new DeltaWsMessage.Ignored("malformed"));
    assertThat(codec.decode("{\"type\":\"l2_updates\"}"))
        .isEqualTo(new DeltaWsMessage.Ignored("l2_updates"));
    assertThat(codec.decode("{\"type\":\"v2/ticker\",\"close\":1}"))
        .isInstanceOf(DeltaWsMessage.Ignored.class);
    assertThat(codec.decode("{}")).isEqualTo(new DeltaWsMessage.Ignored("unknown"));
  }
}
