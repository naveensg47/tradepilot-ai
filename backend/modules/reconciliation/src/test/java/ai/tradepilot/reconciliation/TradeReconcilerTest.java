package ai.tradepilot.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.RealMarketFrame;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingProperties;
import ai.tradepilot.execution.manager.ExitPlan;
import ai.tradepilot.execution.manager.InMemoryTradeManagementRepository;
import ai.tradepilot.execution.manager.ManagementStage;
import ai.tradepilot.execution.manager.StopRestorer;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.manager.TradeManager;
import ai.tradepilot.execution.manager.TradeManagerSettings;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEvent;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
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
  private final InMemoryTradeManagementRepository plans = new InMemoryTradeManagementRepository();
  private TradeReconciler reconciler;

  @BeforeEach
  void setUp() {
    TradeLock lock = new TradeLock();
    LivePriceBook prices = new LivePriceBook();
    TradeManager manager =
        new TradeManager(
            exchange,
            trades,
            plans,
            prices,
            lock,
            TradeManagerSettings.defaults(),
            clock,
            ExchangeOwner.of(USER));
    when(exchange.tradingConfigured()).thenReturn(true);
    when(accounts.designatedOwner()).thenReturn(Optional.of(USER));
    when(exchange.getPositions()).thenReturn(List.of());
    when(exchange.getOpenOrders()).thenReturn(List.of());
    reconciler =
        new TradeReconciler(
            exchange,
            trades,
            accounts,
            status,
            prices,
            TradingProperties.defaults(),
            clock,
            plans,
            lock,
            new StopRestorer(
                exchange,
                trades,
                plans,
                RealMarketFrame.exchangeOnly(prices, trades),
                manager,
                clock));
  }

  /** Another order under the entry's client id never opens the trade. */
  @Test
  void conflictingLookupCannotOpenWaitingEntry() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    ExchangeOrder other =
        ExchangeOrder.basic(
            999,
            "tp-1",
            "BTCUSD",
            OrderSide.BUY,
            OrderType.LIMIT,
            50,
            0,
            null,
            OrderState.FILLED,
            CREATED);
    when(exchange.findOrder("tp-1"))
        .thenReturn(Optional.of(other))
        .thenReturn(Optional.of(entry(OrderState.FILLED, 0)));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss()));
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(status.problem(USER)).isPresent();
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.OPEN);
    assertThat(status.problem(USER)).isEmpty();
  }

  /** When the client id keeps leading to another order, Delta's own id finds the entry. */
  @Test
  void aLastingConflictIsSettledFromTheOrderHistory() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    ExchangeOrder other =
        ExchangeOrder.basic(
            999,
            "tp-1",
            "BTCUSD",
            OrderSide.BUY,
            OrderType.LIMIT,
            50,
            50,
            null,
            OrderState.CANCELLED,
            CREATED);
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(other));
    when(exchange.getOrderHistory(any(), any())).thenReturn(List.of(other, filledEntry("0.50")));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss()));
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.OPEN);
    assertThat(status.problem(USER)).isEmpty();
  }

  /** The entry itself wins over another order on the book with the same client id. */
  @Test
  void theEntryOnTheBookWinsOverAnOrderWithTheSameClientId() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    ExchangeOrder other =
        ExchangeOrder.basic(
            999,
            "tp-1",
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            50,
            50,
            null,
            OrderState.PENDING,
            CREATED);
    when(exchange.getOpenOrders()).thenReturn(List.of(other, entry(OrderState.OPEN, 50)));
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(status.problem(USER)).isEmpty();
  }

  /** Another order on the book under the entry's client id adds no fills to the trade. */
  @Test
  void conflictingBookOrderCannotInventPartialEntry() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    ExchangeOrder other =
        ExchangeOrder.basic(
            999,
            "tp-1",
            "BTCUSD",
            OrderSide.BUY,
            OrderType.LIMIT,
            50,
            30,
            null,
            OrderState.OPEN,
            CREATED);
    when(exchange.getOpenOrders()).thenReturn(List.of(other));
    reconciler.reconcile();
    assertThat(trades.only().filledContracts()).isZero();
    assertThat(status.problem(USER)).isPresent();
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
  void confirmedCancellationPreservesFillsWhenTheLookupEndpointIsDown() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    clock.set(CREATED.plus(Duration.ofHours(2)));
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 30)));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 25, null)));
    when(exchange.cancelOrder("BTCUSD", 777L)).thenReturn(entry(OrderState.CANCELLED, 25));
    when(exchange.findOrder("tp-1")).thenThrow(new IllegalStateException("offline"));

    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.OPEN);
    assertThat(trades.only().filledContracts()).isEqualTo(25);
    verify(exchange, never()).findOrder(any());
  }

  @Test
  void incompleteCancelledLookupCannotInventAFullPosition() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    ExchangeOrder sparse =
        ExchangeOrder.basic(
            777,
            "tp-1",
            "BTCUSD",
            OrderSide.BUY,
            OrderType.LIMIT,
            50,
            0,
            null,
            OrderState.CANCELLED,
            CREATED);
    when(exchange.findOrder("tp-1"))
        .thenReturn(Optional.of(sparse))
        .thenReturn(Optional.of(entry(OrderState.CANCELLED, 50)));
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trades.only().filledContracts()).isZero();
    assertThat(status.problem(USER)).isPresent();
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.CANCELLED);
  }

  @Test
  void anEntryThatNeverTellsItsFillIsSettledByThePosition() {
    settleUnclearEntry(List.of(new Position("BTCUSD", 20, null)));
    assertThat(trades.only().status()).isEqualTo(TradeStatus.OPEN);
    assertThat(trades.only().filledContracts()).isEqualTo(20);
  }

  @Test
  void anEntryThatNeverTellsItsFillEndsWhenThereIsNoPosition() {
    settleUnclearEntry(List.of());
    assertThat(trades.only().status()).isEqualTo(TradeStatus.CANCELLED);
    assertThat(status.problem(USER)).isEmpty();
  }

  /** Two passes over a cancelled entry that leaves out its unfilled size. */
  private void settleUnclearEntry(List<Position> positions) {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    when(exchange.getPositions()).thenReturn(positions);
    when(exchange.findOrder("tp-1"))
        .thenReturn(
            Optional.of(
                ExchangeOrder.basic(
                    777,
                    "tp-1",
                    "BTCUSD",
                    OrderSide.BUY,
                    OrderType.LIMIT,
                    50,
                    0,
                    null,
                    OrderState.CANCELLED,
                    CREATED)));
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    reconciler.reconcile();
  }

  @Test
  void aCancelReplyWithoutAFillPriceIsNotTakenAsAFill() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    clock.set(CREATED.plus(Duration.ofHours(2)));
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 50)));
    when(exchange.cancelOrder("BTCUSD", 777L))
        .thenReturn(
            ExchangeOrder.basic(
                777,
                "tp-1",
                "BTCUSD",
                OrderSide.BUY,
                OrderType.LIMIT,
                50,
                0,
                null,
                OrderState.CANCELLED,
                CREATED));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.CANCELLED, 50)));

    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.EXPIRED);
  }

  @Test
  void staleCancelReplyCannotEraseAKnownPartialFill() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    clock.set(CREATED.plus(Duration.ofHours(2)));
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 30)));
    when(exchange.cancelOrder("BTCUSD", 777L)).thenReturn(entry(OrderState.CANCELLED, 50));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.CANCELLED, 30)));

    reconciler.reconcile();

    verify(exchange).findOrder("tp-1");
    assertThat(trades.only().filledContracts()).isEqualTo(20);
    assertThat(trades.only().status()).isEqualTo(TradeStatus.OPEN);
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
  void lookupOnlyPartialEntryRecordsExposureOnce() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.OPEN, 30)));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 20, null)));
    reconciler.reconcile();
    reconciler.reconcile();
    ManagedTrade t = trades.only();
    assertThat(t.filledContracts()).isEqualTo(20);
    assertThat(t.status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trades.events(t.id())).filteredOn(e -> e.type() == TradeEventType.FILLED).hasSize(1);
  }

  @Test
  void sparseRestingEntryCannotInventFillsOrBlockExpiry() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    ExchangeOrder sparse =
        ExchangeOrder.basic(
            777,
            "tp-1",
            "BTCUSD",
            OrderSide.BUY,
            OrderType.LIMIT,
            50,
            0,
            null,
            OrderState.OPEN,
            CREATED);
    when(exchange.getOpenOrders()).thenReturn(List.of(sparse));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.OPEN, 50)));
    reconciler.reconcile();
    assertThat(trades.only().filledContracts()).isZero();
    clock.set(CREATED.plus(Duration.ofHours(2)));
    when(exchange.cancelOrder("BTCUSD", 777L)).thenReturn(entry(OrderState.CANCELLED, 50));
    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.EXPIRED);
    assertThat(trades.only().filledContracts()).isZero();
  }

  /** R05: part of a resting entry filled is recorded once; the trade still waits for the rest. */
  @Test
  void aPartlyFilledRestingEntryRecordsItsExposureOnce() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 30)));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 20, null)));

    reconciler.reconcile();
    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(t.filledContracts()).isEqualTo(20);
    assertThat(t.entryPrice()).isEqualByComparingTo("96000");
    assertThat(t.note()).contains("20 of 50");
    assertThat(trades.events(t.id()))
        .filteredOn(e -> e.type() == TradeEventType.FILLED)
        .singleElement()
        .satisfies(e -> assertThat(e.detail()).contains("partly filled: 20 of 50"));
    verify(exchange, never()).cancelOrder(any(), anyLong());
    assertThat(status.problem(USER))
        .as("contracts held without a stop pause new trades")
        .hasValueSatisfying(p -> assertThat(p).contains("partly filled BTCUSD entry"));

    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 30), stopLoss()));
    reconciler.reconcile();
    assertThat(status.problem(USER)).isEmpty();
  }

  /** R05: when the partly filled entry expires, the rest is cancelled and the 20 held open. */
  @Test
  void aPartlyFilledEntryThatExpiresOpensWithWhatFilled() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    clock.set(CREATED.plus(Duration.ofHours(2)));
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 30)));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.of(entry(OrderState.CANCELLED, 30)));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 20, null)));

    reconciler.reconcile();

    verify(exchange).cancelOrder("BTCUSD", 777L);
    ManagedTrade t = trades.only();
    assertThat(t.status()).isEqualTo(TradeStatus.OPEN);
    assertThat(t.filledContracts()).isEqualTo(20);
  }

  @Test
  void staleLookupAfterAnOutageCannotWriteOffAnExistingPartialFill() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 20, null)));
    when(exchange.getOpenOrders())
        .thenReturn(List.of(entry(OrderState.OPEN, 30), stopLoss()))
        .thenReturn(List.of(stopLoss()));
    when(exchange.findOrder("tp-1"))
        .thenThrow(new IllegalStateException("offline"))
        .thenReturn(Optional.of(entry(OrderState.CANCELLED, 50)))
        .thenReturn(Optional.of(entry(OrderState.CANCELLED, 30)));

    reconciler.reconcile();
    reconciler.reconcile();
    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trades.only().filledContracts()).isEqualTo(20);
    assertThat(status.problem(USER)).isPresent();

    reconciler.reconcile();
    assertThat(trades.only().status()).isEqualTo(TradeStatus.OPEN);
    assertThat(trades.only().filledContracts()).isEqualTo(20);
    assertThat(status.problem(USER)).isEmpty();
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

  /**
   * A market taken again within a minute: the last trade's exits are still on the page, but this
   * trade gets only its own exit price, fees and reason.
   */
  @Test
  void theExitOfTheTradeBeforeIsNotCounted() {
    save(open());
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(
            List.of(
                exit(StopKind.STOP_LOSS, "94990", "0.60"),
                filledEntry("0.50"),
                earlierExit("tmx-41", CREATED.minusSeconds(20)),
                earlierExit(null, CREATED.minusSeconds(30))));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.exitPrice()).isEqualByComparingTo("94990");
    assertThat(t.exitReason()).isEqualTo(ExitReason.STOP_LOSS);
    assertThat(t.fees()).isEqualByComparingTo("1.10");
    assertThat(t.pnl()).isEqualByComparingTo("-51.60");
  }

  /** The entry is not on the page: a closing order still names the trade it was sent for. */
  @Test
  void anotherTradesClosingOrderIsNotCountedWithoutTheEntry() {
    save(open());
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(
            List.of(
                exit(StopKind.STOP_LOSS, "94990", "0.60"),
                earlierExit("tmx-41-2", CREATED.minusSeconds(20))));

    reconciler.reconcile();

    assertThat(trades.only().exitPrice()).isEqualByComparingTo("94990");
  }

  /** A cancellation without details never hides the copy of the same exit that has its price. */
  @Test
  void incompleteDuplicateCannotHideAPricedExit() {
    save(open());
    ExchangeOrder sparse =
        ExchangeOrder.basic(
            888,
            null,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            50,
            0,
            null,
            OrderState.CANCELLED,
            CREATED.plusSeconds(900));
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(
            List.of(sparse, exit(StopKind.STOP_LOSS, "94990", "0.60"), filledEntry("0.50")));
    reconciler.reconcile();
    ManagedTrade t = trades.only();
    assertThat(t.exitPrice()).isEqualByComparingTo("94990");
    assertThat(t.fees()).isEqualByComparingTo("1.10");
    assertThat(t.exitReason()).isEqualTo(ExitReason.STOP_LOSS);
    assertThat(t.note()).isNull();
  }

  /** R06: an exit returned twice by overlapping pages counts once, with its fee once. */
  @Test
  void anExitSeenTwiceCountsOnce() {
    save(open());
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(
            List.of(
                exit(StopKind.STOP_LOSS, "94990", "0.60"),
                exit(StopKind.STOP_LOSS, "94990", "0.60"),
                filledEntry("0.50"),
                filledEntry("0.50")));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.fees()).isEqualByComparingTo("1.10");
    assertThat(t.pnl()).isEqualByComparingTo("-51.60");
    assertThat(t.note()).isNull();
  }

  /**
   * R06: ten partial exits of 5, with only two on the page Delta returned. The result is marked
   * provisional, and each exit's fee is counted for the contracts it closed.
   */
  @Test
  void missingExitsMakeTheResultProvisional() {
    save(open());
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(
            List.of(
                partialExit(902, 5, "95100", "0.06"),
                partialExit(901, 5, "95000", "0.06"),
                filledEntry("0.50")));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.status()).isEqualTo(TradeStatus.CLOSED);
    assertThat(t.exitPrice()).isEqualByComparingTo("95050");
    assertThat(t.fees()).isEqualByComparingTo("0.62");
    assertThat(t.note()).contains("provisional").contains("10 of 50");
  }

  /** R06: an exit order larger than what is left pays only its share of the fee. */
  @Test
  void anOversizedExitPaysOnlyItsShareOfTheFee() {
    save(open());
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(List.of(partialExit(903, 100, "97000", "1.00"), filledEntry("0.50")));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    // 50 of the 100 contracts belong to this trade: half the 1.00 fee.
    assertThat(t.fees()).isEqualByComparingTo("1.00");
    assertThat(t.note()).isNull();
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
  void aTrailedStopAfterAPartialExitAddsUpBothExits() {
    ManagedTrade t0 = save(open());
    plans.save(managed(t0.id(), ManagementStage.TRAILING, 25, null));
    ExchangeOrder partial =
        new ExchangeOrder(
            901,
            "tm1-" + t0.id(),
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            25,
            0,
            null,
            OrderState.FILLED,
            CREATED.plusSeconds(600),
            new BigDecimal("97000"),
            new BigDecimal("0.30"),
            true,
            null);
    ExchangeOrder stop =
        new ExchangeOrder(
            902,
            null,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            25,
            0,
            null,
            OrderState.FILLED,
            CREATED.plusSeconds(1200),
            new BigDecimal("97400"),
            new BigDecimal("0.30"),
            true,
            StopKind.STOP_LOSS);
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(List.of(stop, partial, filledEntry("0.50")));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.exitReason()).isEqualTo(ExitReason.TRAILING_STOP);
    assertThat(t.exitPrice()).isEqualByComparingTo("97200");
    // (97,200 - 96,000) x 50 x 0.001 = 60, minus 1.10 fees.
    assertThat(t.pnl()).isEqualByComparingTo("58.90");
  }

  @Test
  void aCloseSentByTheManagerKeepsItsReason() {
    ManagedTrade t0 = save(open());
    plans.save(managed(t0.id(), ManagementStage.EXITING, 50, ExitReason.TIME_STOP));
    ExchangeOrder close =
        new ExchangeOrder(
            903,
            "tmx-" + t0.id(),
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            50,
            0,
            null,
            OrderState.FILLED,
            CREATED.plusSeconds(600),
            new BigDecimal("96100"),
            BigDecimal.ZERO,
            true,
            null);
    when(exchange.getOrderHistory(any(), any())).thenReturn(List.of(close, filledEntry("0")));

    reconciler.reconcile();

    assertThat(trades.only().exitReason()).isEqualTo(ExitReason.TIME_STOP);
  }

  /**
   * On Delta the bracket's stop is as old as the entry and may still carry the entry's full size.
   * It must not take the contracts, and so the profit, of the part sold at target 1.
   */
  @Test
  void theStopIsOlderThanThePartialButClosesTheTrade() {
    ManagedTrade t0 = save(open());
    plans.save(managed(t0.id(), ManagementStage.BREAK_EVEN, 25, null));
    when(exchange.getOrderHistory(any(), any()))
        .thenReturn(
            List.of(
                order(902, "tm1-" + t0.id(), 25, CREATED.plusSeconds(600), "97000", null),
                order(901, null, 50, CREATED.plusSeconds(1), "96100", StopKind.STOP_LOSS),
                filledEntry("0.50")));

    reconciler.reconcile();

    ManagedTrade t = trades.only();
    assertThat(t.exitPrice()).isEqualByComparingTo("96550");
    assertThat(t.exitReason()).isEqualTo(ExitReason.BREAK_EVEN);
  }

  @Test
  void theOpenSizeAfterAPartialExitIsNotAMismatch() {
    ManagedTrade t0 = save(open());
    plans.save(managed(t0.id(), ManagementStage.BREAK_EVEN, 25, null));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 25, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss()));

    reconciler.reconcile();

    assertThat(status.problem(USER)).isEmpty();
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
  void visiblePartialEntrySurvivesAnEmptyLookupAfterGiveUpTime() {
    save(trade(TradeStatus.UNCONFIRMED));
    clock.set(CREATED.plus(Duration.ofMinutes(3)));
    when(exchange.findOrder("tp-1")).thenReturn(Optional.empty());
    when(exchange.getOpenOrders()).thenReturn(List.of(entry(OrderState.OPEN, 30)));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 20, null)));

    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trades.only().exchangeOrderId()).isEqualTo(777L);
    assertThat(trades.only().filledContracts()).isEqualTo(20);
    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("no stop-loss"));
  }

  @Test
  void aLookupWithoutTheSymbolStillConfirmsTheEntry() {
    save(trade(TradeStatus.UNCONFIRMED));
    when(exchange.findOrder("tp-1"))
        .thenReturn(
            Optional.of(
                ExchangeOrder.basic(
                    777,
                    null,
                    null,
                    OrderSide.BUY,
                    OrderType.LIMIT,
                    50,
                    50,
                    null,
                    OrderState.OPEN,
                    CREATED)));

    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
  }

  @Test
  void anUnconfirmedEntryCannotAdoptAConflictingBookOrder() {
    save(trade(TradeStatus.UNCONFIRMED));
    ExchangeOrder other =
        ExchangeOrder.basic(
            777,
            "tp-1",
            "BTCUSD",
            OrderSide.SELL,
            OrderType.LIMIT,
            50,
            50,
            null,
            OrderState.OPEN,
            CREATED);
    when(exchange.getOpenOrders()).thenReturn(List.of(other));

    reconciler.reconcile();

    assertThat(trades.only().status()).isEqualTo(TradeStatus.UNCONFIRMED);
    assertThat(status.problem(USER)).isPresent();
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
  void undersizedStopCannotClearTheEntryPause() {
    save(open());
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    ExchangeOrder small = stopLoss(888, 20);
    when(exchange.getOpenOrders())
        .thenReturn(List.of(small, small))
        .thenReturn(List.of(small, stopLoss(889, 30)));

    reconciler.reconcile();
    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("BTCUSD", "no stop-loss"));

    reconciler.reconcile();
    assertThat(status.problem(USER)).isEmpty();
  }

  @Test
  void aStopWithoutAReportedSizeCountsAsCoveringThePosition() {
    save(open());
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss(888, 0)));

    reconciler.reconcile();

    assertThat(status.problem(USER)).isEmpty();
  }

  /** A stop on the book with a size but no unfilled size still guards that size, and no more. */
  @Test
  void aStopWithoutAnUnfilledSizeCountsWithItsFullSize() {
    save(open());
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    when(exchange.getOpenOrders())
        .thenReturn(List.of(unsizedStop(50)))
        .thenReturn(List.of(unsizedStop(20)));

    reconciler.reconcile();
    assertThat(status.problem(USER)).isEmpty();

    reconciler.reconcile();
    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("no stop-loss"));
  }

  /** A working stop for this many contracts whose unfilled size Delta left out. */
  private static ExchangeOrder unsizedStop(long size) {
    ExchangeOrder s = stopLoss(888, size);
    return new ExchangeOrder(
        s.exchangeOrderId(),
        s.clientOrderId(),
        s.symbol(),
        s.side(),
        s.type(),
        size,
        0,
        s.limitPrice(),
        s.state(),
        s.createdAt(),
        s.averageFillPrice(),
        s.commission(),
        s.reduceOnly(),
        s.stopKind());
  }

  @Test
  void waitingEntryCannotExplainLargerExposure() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 30, null)));
    when(exchange.getOpenOrders())
        .thenReturn(List.of(entry(OrderState.OPEN, 30), stopLoss(888, 20)))
        .thenReturn(List.of(entry(OrderState.OPEN, 20), stopLoss(888, 30)));
    reconciler.reconcile();
    assertThat(status.readyForEntry(USER)).isFalse();
    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("BTCUSD", "30", "20"));
    reconciler.reconcile();
    assertThat(status.readyForEntry(USER)).isTrue();
  }

  @Test
  void partialEntryNeedsEnoughStopContractsForAllFills() {
    save(trade(TradeStatus.WAITING_FOR_ENTRY));
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 20, null)));
    when(exchange.getOpenOrders())
        .thenReturn(List.of(entry(OrderState.OPEN, 30), stopLoss(888, 10)));

    reconciler.reconcile();

    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("no stop-loss"));
  }

  @Test
  void reversedPositionOfTheSameSizePausesEntriesEvenWithAStop() {
    save(open());
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", -50, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss()));

    reconciler.reconcile();

    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("BTCUSD", "opposite"));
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

  /** ADR-0155: the second pass puts the stop back, and new trades may resume at once. */
  @Test
  void aMissingStopIsPutBackAndNewTradesResume() {
    ManagedTrade t = save(open());
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    when(exchange.getInstrument("BTCUSD"))
        .thenReturn(
            new Instrument(
                27,
                "BTCUSD",
                "perpetual_futures",
                new BigDecimal("0.5"),
                new BigDecimal("0.001"),
                true));
    when(exchange.getTicker("BTCUSD"))
        .thenReturn(new Ticker("BTCUSD", null, new BigDecimal("96200"), null, null, null, CREATED));
    when(exchange.placeStopLoss(any(), any(), anyLong(), any(), any()))
        .thenThrow(new ExchangeRejectedException("no", "invalid_stop"))
        .thenReturn(stopLoss());

    reconciler.reconcile();
    assertThat(status.readyForEntry(USER)).isFalse();
    reconciler.reconcile();
    assertThat(status.problem(USER))
        .hasValueSatisfying(
            p -> assertThat(p).contains("no stop-loss on Delta", "refused", "invalid_stop"));
    reconciler.reconcile();

    assertThat(status.readyForEntry(USER)).isTrue();
    assertThat(trades.events(t.id()))
        .extracting(TradeEvent::type)
        .containsExactly(
            TradeEventType.MISMATCH, TradeEventType.MISMATCH, TradeEventType.STOP_RESTORED);
  }

  @Test
  void requiresCleanSnapshotAndRevokesReadinessOnReadFailure() {
    assertThat(status.readyForEntry(USER)).isFalse();
    reconciler.reconcile();
    assertThat(status.readyForEntry(USER)).isTrue();
    when(exchange.getPositions()).thenThrow(new IllegalStateException("offline"));
    reconciler.reconcile();
    assertThat(status.readyForEntry(USER)).isFalse();
  }

  @Test
  void orphanOrderAndLegacyOwnerAreNotRecognizedAsSafe() {
    assertThat(reconciler.mismatch(USER, List.of(), List.of(), List.of(entry(OrderState.OPEN, 50))))
        .contains("untracked order");
    assertThat(reconciler.mismatch(UUID.randomUUID(), List.of(open()), List.of(), List.of()))
        .contains("Legacy live trades");
  }

  @Test
  void oldStopCannotProtectANewTradeOnTheSameMarket() {
    ManagedTrade current = save(open());
    ExchangeOrder old =
        new ExchangeOrder(
            999,
            "tps-" + (current.id() + 1) + "-1",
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
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(old)).thenReturn(List.of(stopLoss()));
    when(exchange.cancelOrder("BTCUSD", 999L)).thenReturn(old);
    reconciler.reconcile();
    assertThat(status.readyForEntry(USER)).isFalse();
    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("untracked order"));
    reconciler.reconcile();
    assertThat(status.readyForEntry(USER)).isTrue();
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

  /** The manager's state of a trade in a given stage. */
  private static TradeManagement managed(
      long tradeId, ManagementStage stage, long open, ExitReason reason) {
    return new TradeManagement(
        tradeId,
        Timeframe.H1,
        new BigDecimal("97000"),
        null,
        new BigDecimal("300"),
        ExitPlan.STANDARD,
        stage,
        new BigDecimal("96100"),
        open,
        new BigDecimal("98000"),
        50 - open,
        CREATED,
        null,
        CREATED.plus(Duration.ofHours(24)),
        null,
        null,
        null,
        reason,
        reason == null ? 0 : 1,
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

  /** A filled close of the trade before, at a price far from this trade's own exit. */
  private static ExchangeOrder earlierExit(String clientOrderId, Instant at) {
    return new ExchangeOrder(
        at.getEpochSecond(),
        clientOrderId,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        50,
        0,
        null,
        OrderState.FILLED,
        at,
        new BigDecimal("99000"),
        new BigDecimal("9.99"),
        true,
        null);
  }

  /** A filled closing order created at a given moment. */
  private static ExchangeOrder order(
      long id, String clientOrderId, long size, Instant at, String price, StopKind kind) {
    return new ExchangeOrder(
        id,
        clientOrderId,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        size,
        0,
        null,
        OrderState.FILLED,
        at,
        new BigDecimal(price),
        BigDecimal.ZERO,
        true,
        kind);
  }

  /** A filled reduce-only sell of {@code size} contracts (one of several exits). */
  private static ExchangeOrder partialExit(long id, long size, String price, String fee) {
    return new ExchangeOrder(
        id,
        null,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.LIMIT,
        size,
        0,
        new BigDecimal(price),
        OrderState.FILLED,
        CREATED.plusSeconds(900 + id),
        new BigDecimal(price),
        new BigDecimal(fee),
        true,
        null);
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
    return stopLoss(888, 50);
  }

  private static ExchangeOrder stopLoss(long id, long contracts) {
    return new ExchangeOrder(
        id,
        null,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        contracts,
        contracts,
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

  @Test
  void exchangeExposureRemainsUnderReconciliationAfterOwnerGoesToPaper() {
    save(open());
    when(accounts.exchangeAccount()).thenReturn(Optional.empty());
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 50, null)));
    reconciler.reconcile();
    assertThat(status.problem(USER))
        .hasValueSatisfying(p -> assertThat(p).contains("no stop-loss"));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLoss()));
    reconciler.reconcile();
    assertThat(status.problem(USER)).isEmpty();
  }
}
