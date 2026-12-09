package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phase 2c check against the real Delta India <b>testnet</b> (ADR-0024): opens and closes one tiny
 * BTCUSD position with a bracket, and prints what Delta reports at each step, so the field names
 * the autopilot relies on can be confirmed (wallet asset, stop-loss leg type, fill price, fees,
 * order history), and what the trade manager relies on (ADR-0026): a reduce-only partial exit keeps
 * the stop-loss leg, and the stop can be moved in place. Skipped unless {@code DELTA_API_KEY} is
 * set; refuses to run against anything but a testnet host.
 *
 * <p>Run locally with {@code ./gradlew :modules:exchange-delta:bracketSmoke}. It buys 2 contracts
 * (0.002 BTC of test money) and always closes them again, even when a step fails.
 */
@Tag("testnet-trade")
@EnabledIfEnvironmentVariable(named = "DELTA_API_KEY", matches = ".+")
class DeltaBracketSmokeTest {

  private static final String SYMBOL = "BTCUSD";

  @Test
  void opensABracketedPositionAndClosesIt() throws InterruptedException {
    URI base =
        URI.create(
            System.getenv().getOrDefault("DELTA_BASE_URL", "https://cdn-ind.testnet.deltaex.org"));
    assertThat(base.getHost()).as("only ever run on the testnet").contains("testnet");
    var properties =
        new DeltaProperties(
            base,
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
            DeltaHttpPolicies.restClient(properties),
            new DeltaSigner(properties.credentials(), Clock.systemUTC()),
            JsonMapper.builder().build(),
            DeltaHttpPolicies.rateLimiter(properties),
            DeltaHttpPolicies.retry(properties));
    var gateway = new DeltaExchangeGateway(client, properties);
    Instant start = Instant.now();

    Instrument btc = gateway.getInstrument(SYMBOL);
    BigDecimal mark = gateway.getTicker(SYMBOL).markPrice();
    BigDecimal balance = gateway.getBalance("USD");
    say("1. Wallet USD balance: " + balance.toPlainString() + ", BTCUSD mark " + mark);
    gateway.setLeverage(SYMBOL, new BigDecimal("5"));
    say("2. Order leverage set to 5x");

    String id = "smoke-br-" + start.getEpochSecond();
    try {
      ExchangeOrder entry =
          gateway.placeOrder(
              new OrderRequest(
                  SYMBOL,
                  OrderSide.BUY,
                  OrderType.LIMIT,
                  2,
                  tick(mark.multiply(new BigDecimal("1.002")), btc),
                  id,
                  tick(mark.multiply(new BigDecimal("0.98")), btc),
                  tick(mark.multiply(new BigDecimal("1.02")), btc),
                  false));
      say("3. Entry accepted: " + entry);

      ExchangeOrder filled = waitForFill(gateway, id);
      say("4. Entry by client order id: " + filled);
      assertThat(filled.state()).isEqualTo(OrderState.FILLED);
      assertThat(filled.averageFillPrice()).as("average_fill_price").isNotNull();

      List<ExchangeOrder> open =
          gateway.getOpenOrders().stream().filter(o -> SYMBOL.equals(o.symbol())).toList();
      say("5. Open BTCUSD orders after the fill (expect a STOP_LOSS and a TAKE_PROFIT leg):");
      open.forEach(o -> say("   " + o));
      List<Position> positions = gateway.getPositions();
      say("6. Positions: " + positions);
      assertThat(open).as("stop-loss leg of the bracket").anyMatch(ExchangeOrder::isStopLoss);

      // Trade manager checks (ADR-0026): a partial exit keeps the stop, and the stop can move.
      ExchangeOrder partial =
          gateway.placeOrder(
              new OrderRequest(
                  SYMBOL,
                  OrderSide.SELL,
                  OrderType.MARKET,
                  1,
                  null,
                  "smoke-pt-" + start.getEpochSecond(),
                  null,
                  null,
                  true));
      say("6a. Partial exit of 1 contract: " + partial);
      Thread.sleep(1000);
      say("6b. Positions after the partial exit (expect size 1): " + gateway.getPositions());
      ExchangeOrder stop =
          gateway.getOpenOrders().stream()
              .filter(o -> SYMBOL.equals(o.symbol()) && o.isStopLoss())
              .findFirst()
              .orElseThrow(
                  () -> new AssertionError("The stop-loss leg is gone after a partial exit"));
      say("6c. Stop-loss leg after the partial exit (expect it still there): " + stop);
      BigDecimal tighter = tick(mark.multiply(new BigDecimal("0.99")), btc);
      ExchangeOrder moved = gateway.editStopPrice(SYMBOL, stop.exchangeOrderId(), tighter);
      say("6d. Stop moved to " + tighter.toPlainString() + ": " + moved);
    } finally {
      close(gateway, start);
    }

    List<ExchangeOrder> history = gateway.getOrderHistory(SYMBOL, start.minusSeconds(60));
    say("8. Order history since the start (expect entry and exit with fill price and fees):");
    history.forEach(o -> say("   " + o));
    assertThat(history).anyMatch(o -> id.equals(o.clientOrderId()));
    say("Bracket smoke test passed.");
  }

  /** Polls the entry by its client order id until it fills or 15 s pass. */
  private static ExchangeOrder waitForFill(DeltaExchangeGateway gateway, String id)
      throws InterruptedException {
    Optional<ExchangeOrder> order = Optional.empty();
    for (int i = 0; i < 15; i++) {
      order = gateway.findOrder(id);
      if (order.isPresent() && order.get().state() == OrderState.FILLED) {
        break;
      }
      Thread.sleep(1000);
    }
    return order.orElseThrow(() -> new AssertionError("Entry " + id + " not found on Delta"));
  }

  /** Closes the BTCUSD position with a reduce-only market order and cancels leftover legs. */
  private static void close(DeltaExchangeGateway gateway, Instant start) {
    for (Position p : gateway.getPositions()) {
      if (SYMBOL.equals(p.symbol()) && p.isOpen()) {
        ExchangeOrder exit =
            gateway.placeOrder(
                new OrderRequest(
                    SYMBOL,
                    p.closingSide(),
                    OrderType.MARKET,
                    Math.abs(p.size()),
                    null,
                    "smoke-cl-" + start.getEpochSecond(),
                    null,
                    null,
                    true));
        say("7. Closed the position: " + exit);
      }
    }
    for (ExchangeOrder o : gateway.getOpenOrders()) {
      if (SYMBOL.equals(o.symbol()) && o.stopKind() != null) {
        gateway.cancelOrder(SYMBOL, o.exchangeOrderId());
        say("   Cancelled a leftover leg: " + o.exchangeOrderId());
      }
    }
  }

  /** Rounds a price to the instrument's tick size. */
  private static BigDecimal tick(BigDecimal price, Instrument instrument) {
    return price
        .divide(instrument.tickSize(), 0, RoundingMode.HALF_UP)
        .multiply(instrument.tickSize());
  }

  /** Prints a step for the person running the test. */
  private static void say(String line) {
    System.out.println("[bracket-smoke] " + line);
  }
}
