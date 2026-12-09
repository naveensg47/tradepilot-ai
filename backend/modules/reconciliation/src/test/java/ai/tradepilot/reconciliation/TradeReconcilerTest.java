package ai.tradepilot.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingProperties;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests following real trades on the exchange and pausing on a mismatch. */
class TradeReconcilerTest {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Instant CREATED = Instant.parse("2026-12-09T10:00:20Z");

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private final ReconciliationStatus status = new ReconciliationStatus();
  private final MutableClock clock = new MutableClock(CREATED.plusSeconds(40));
  private TradeReconciler reconciler;

  @BeforeEach
  void setUp() {
    when(exchange.tradingConfigured()).thenReturn(true);
    when(accounts.exchangeAccount()).thenReturn(Optional.of(USER));
    when(exchange.getPositions()).thenReturn(List.of());
    when(exchange.getOpenOrders()).thenReturn(List.of());
    reconciler =
        new TradeReconciler(
            exchange,
            trades,
            accounts,
            status,
            new LivePriceBook(),
            TradingProperties.defaults(),
            clock);
  }

  @Test
  void aFilledEntryOpensTheTrade() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.FILLED, 0)));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss()));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.status()).isEqualTo(TradeStatus.OPEN);
    assertThat(t.entryPrice()).isEqualByComparingTo("96000");
    assertThat(t.filledContracts()).isEqualTo(50);
    assertThat(status.problem(USER)).isEmpty();
  }

  @Test
  void anUnfilledEntryIsCancelledAfterOneCandle() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    clock.set(CREATED.plus(Duration.ofHours(2)));
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 50)));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.CANCELLED, 50)));

    reconciler.reconcile();

    verify(exchange).cancelOrder("BTCUSD", 777L);
    assertThat(trades.only().status()).isEqualTo(TradeStatus.EXPIRED);
  }

  @Test
  void aStoppedOutTradeClosesWithFeesAndALoss() {
    save(open());
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(
            List.of(
                exit(StopKind.STOP_LOSS, "94990", "0.60"), // newest first
                otherInstrument(),
                filledEntry("0.50")));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.status()).isEqualTo(TradeStatus.CLOSED);
    assertThat(t.exitReason()).isEqualTo(ExitReason.STOP_LOSS);
    assertThat(t.exitPrice()).isEqualByComparingTo("94990");
    assertThat(t.fees()).isEqualByComparingTo("1.10");
    // (94,990 - 96,000) x 50 x 0.001 = -50.50, minus 1.10 fees.
    assertThat(t.pnl()).isEqualByComparingTo("-51.60");
  }

  @Test
  void aShortThatHitsItsTargetMakesMoney() {
    save(
        new ManagedTrade(
            null,
            1,
            9,
            USER,
            "BTCUSD",
            Direction.SHORT,
            TradeStatus.OPEN,
            "tp-1",
            777L,
            50,
            50,
            new BigDecimal("0.001"),
            new BigDecimal("96000"),
            new BigDecimal("97000"),
            new BigDecimal("93000"),
            new BigDecimal("96000"),
            null,
            null,
            null,
            new BigDecimal("0.5"),
            null,
            null,
            null,
            null,
            CREATED.plus(Duration.ofHours(1)),
            CREATED,
            CREATED,
            null,
            CREATED));
    ExchangeOrder tp =
        new ExchangeOrder(
            900,
            null,
            "BTCUSD",
            OrderSide.BUY,
            OrderType.MARKET,
            50,
            0,
            null,
            OrderState.FILLED,
            CREATED.plusSeconds(600),
            new BigDecimal("93000"),
            BigDecimal.ZERO,
            true,
            StopKind.TAKE_PROFIT);
    when(exchange.getOrderHistory(any(), any())).thenReturn(List.of(tp));

    reconciler.reconcile();

    assertThat(trades.only().pnl()).isEqualByComparingTo("150");
    assertThat(trades.only().exitReason()).isEqualTo(ExitReason.TAKE_PROFIT);
  }

  @Test
  void anOrderWhoseAnswerWasLostIsFoundByItsClientId() {
    save(trade(TradeStatus.UNCONFIRMED));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.OPEN, 50)));
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 50)));

    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trades.only().exchangeOrderId()).isEqualTo(777L);
  }

  @Test
  void anOrderThatNeverArrivedIsRejectedAfterTheGiveUpTime() {
    save(trade(TradeStatus.UNCONFIRMED));
    clock.set(CREATED.plus(Duration.ofMinutes(3)));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.empty());

    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.REJECTED);
  }

  @Test
  void aPlacingTradeIsLeftAloneWhileThePlacerWorks() {
    save(trade(TradeStatus.PLACING));
    clock.set(CREATED.plusSeconds(5));

    reconciler.reconcile();

    verify(exchange, never()).findOrder(any());
  }

  @Test
  void anOpenTradeWithoutItsStopPausesNewTrades() {
    save(open());
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));

    reconciler.reconcile();

    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("no stop-loss"));

    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss()));
    reconciler.reconcile();

    assertThat(status.problem(USER)).isEmpty();
  }

  @Test
  void anUnknownPositionPausesNewTrades() {
    when(exchange.getPositions()).thenReturn(List.of(new Position("XAUTUSD", -3, null)));

    reconciler.reconcile();

    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("XAUTUSD position the app did not open"));
  }

  @Test
  void anUnreachableExchangePausesAfterThreeFailedReads() {
    when(exchange.getPositions()).thenThrow(new IllegalStateException("down"));

    reconciler.reconcile();
    reconciler.reconcile();
    assertThat(status.problem(USER)).isEmpty();
    reconciler.reconcile();

    assertThat(status.problem(USER)).isPresent();
  }

  /** Saves a trade and returns it with its id. */
  private ManagedTrade save(ManagedTrade t) {
    return trades.insert(t).orElseThrow();
  }

  /** A long BTC trade of 50 contracts, entry 96,000, stop 95,000, target 99,000. */
  private static ManagedTrade trade(TradeStatus status) {
    return new ManagedTrade(
        null,
        1,
        9,
        USER,
        "BTCUSD",
        Direction.LONG,
        status,
        "tp-1",
        status == TradeStatus.WAITING_FOR_ENTRY ? 777L : null,
        50,
        0,
        new BigDecimal("0.001"),
        new BigDecimal("96000"),
        new BigDecimal("95000"),
        new BigDecimal("99000"),
        null,
        null,
        null,
        null,
        new BigDecimal("0.5"),
        new BigDecimal("50"),
        new BigDecimal("10000"),
        null,
        null,
        CREATED.plus(Duration.ofMinutes(100)),
        CREATED,
        null,
        null,
        CREATED);
  }

  /** The same trade, open at 96,000. */
  private static ManagedTrade open() {
    return trade(TradeStatus.WAITING_FOR_ENTRY).opened(50, new BigDecimal("96000"), CREATED);
  }

  /** The entry order in a given state. */
  private static ExchangeOrder entry(OrderState state, long unfilled) {
    return new ExchangeOrder(
        777,
        "tp-1",
        "BTCUSD",
        OrderSide.BUY,
        OrderType.LIMIT,
        50,
        unfilled,
        new BigDecimal("96000"),
        state,
        CREATED,
        unfilled == 50 ? null : new BigDecimal("96000"),
        null,
        false,
        null);
  }

  /** The filled entry in the history, with its fee. */
  private static ExchangeOrder filledEntry(String fee) {
    return new ExchangeOrder(
        777,
        "tp-1",
        "BTCUSD",
        OrderSide.BUY,
        OrderType.LIMIT,
        50,
        0,
        new BigDecimal("96000"),
        OrderState.FILLED,
        CREATED,
        new BigDecimal("96000"),
        new BigDecimal(fee),
        false,
        null);
  }

  /** A filled exit leg. */
  private static ExchangeOrder exit(StopKind kind, String price, String fee) {
    return new ExchangeOrder(
        888,
        null,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        50,
        0,
        null,
        OrderState.FILLED,
        CREATED.plusSeconds(900),
        new BigDecimal(price),
        new BigDecimal(fee),
        true,
        kind);
  }

  /** A filled sell on another instrument, which must never count as this trade's exit. */
  private static ExchangeOrder otherInstrument() {
    return new ExchangeOrder(
        950,
        null,
        "XAUTUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        50,
        0,
        null,
        OrderState.FILLED,
        CREATED.plusSeconds(300),
        new BigDecimal("2650"),
        BigDecimal.ONE,
        false,
        null);
  }

  /** The untriggered stop-loss leg of the bracket. */
  private static ExchangeOrder stopLoss() {
    return new ExchangeOrder(
        888,
        null,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        50,
        50,
        null,
        OrderState.PENDING,
        CREATED,
        null,
        null,
        true,
        StopKind.STOP_LOSS);
  }

  /** A clock the test moves by hand. */
  static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant start) {
      now = start;
    }

    void set(Instant at) {
      now = at;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
