package ai.tradepilot.execution.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.health.LatencyWatchdog;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import ai.tradepilot.risk.discipline.*;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.openingbell.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Unit tests for {@link TradeManager}: a long BTC trade of 4 contracts entered at 96,000 with its
 * stop at 95,000, target 1 at 97,000 and an ATR of 400 on 1-hour candles.
 */
class TradeManagerTest {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Instant OPENED = Instant.parse("2026-12-09T10:05:00Z");
  static final long STOP_ORDER = 888;

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private final InMemoryTradeManagementRepository plans = new InMemoryTradeManagementRepository();
  private final LivePriceBook prices = new LivePriceBook();
  private final MutableClock clock = new MutableClock(OPENED.plusSeconds(60));
  private TradeManager manager;

  @BeforeEach
  void setUp() {
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.getInstrument("BTCUSD"))
        .thenReturn(
            new Instrument(
                27,
                "BTCUSD",
                "perpetual_futures",
                new BigDecimal("0.5"),
                new BigDecimal("0.001"),
                true));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopOrder()));
    plans.seeds.put(9L, new PlanSeed(Timeframe.H1, new BigDecimal("97000"), new BigDecimal("400")));
    manager =
        new TradeManager(
            exchange,
            trades,
            plans,
            prices,
            new TradeLock(),
            TradeManagerSettings.defaults(),
            clock,
            ExchangeOwner.of(USER));
  }

  @Test
  void theFirstPassStartsThePlanFromTheSignal() {
    ManagedTrade t = save(4);
    price("96200");

    manager.manageAll();

    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.stage()).isEqualTo(ManagementStage.INITIAL);
    assertThat(m.target1()).isEqualByComparingTo("97000");
    assertThat(m.openContracts()).isEqualTo(4);
    assertThat(m.stopNow()).isEqualByComparingTo("95000");
    assertThat(m.timeStopAt()).isNull();
    assertThat(m.bestPrice()).isEqualByComparingTo("96200");
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void target1TakesHalfOffAndMovesTheStopToBreakEven() {
    ManagedTrade t = save(4);
    price("97010");
    when(exchange.placeOrder(any())).thenReturn(filled("tm1-" + t.id(), 2, "97005"));

    manager.manageAll();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange).placeOrder(sent.capture());
    assertThat(sent.getValue().type()).isEqualTo(OrderType.MARKET);
    assertThat(sent.getValue().side()).isEqualTo(OrderSide.SELL);
    assertThat(sent.getValue().size()).isEqualTo(2);
    assertThat(sent.getValue().reduceOnly()).isTrue();
    assertThat(sent.getValue().clientOrderId()).isEqualTo("tm1-" + t.id());
    // 96,000 + 0.1 % buffer for fees.
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("96096"));
    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.stage()).isEqualTo(ManagementStage.BREAK_EVEN);
    assertThat(m.openContracts()).isEqualTo(2);
    assertThat(m.partialContracts()).isEqualTo(2);
    assertThat(m.stopNow()).isEqualByComparingTo("96096");
    assertThat(trades.events)
        .extracting(e -> e.type())
        .contains(TradeEventType.PARTIAL_EXIT, TradeEventType.STOP_MOVED);
  }

  @Test
  void aOneContractTradeOnlyMovesItsStop() {
    ManagedTrade t = save(1);
    price("97010");

    manager.manageAll();

    verify(exchange, never()).placeOrder(any());
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("96096"));
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.BREAK_EVEN);
  }

  @Test
  void theBreakEvenMoveWaitsWhileThePriceIsTooClose() {
    ManagedTrade t = save(1);
    price("97010");
    manager.manageAll();
    plans.save(
        plans
            .rows
            .get(t.id())
            .withStop(new BigDecimal("95000"), ManagementStage.INITIAL, clock.instant()));
    price("96150"); // within 0.25 ATR (100) of 96,096
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());

    manager.manageAll();

    verify(exchange, times(1)).editStopPrice(any(), anyLong(), any());
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.INITIAL);
  }

  @Test
  void trailRetriesAfterTimeoutWithoutWaitingForAnotherCandle() {
    useAtrTrailOnly();
    ManagedTrade t = save(2);
    plans.save(managed(t.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    price("97900");
    manager.onCandleClosed(candleEvent(candle(OPENED.plus(Duration.ofHours(1)), "98000", "97500")));
    when(exchange.editStopPrice(any(), anyLong(), any()))
        .thenThrow(new IllegalStateException("timeout"))
        .thenReturn(stopOrder());
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).stopNow()).isEqualByComparingTo("96096");
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).stopNow()).isEqualByComparingTo("97200");
    manager.manageAll();
    verify(exchange, times(2)).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97200"));
  }

  @Test
  void theStopTrailsAtEachCandleCloseAndNeverLoosens() {
    useAtrTrailOnly();
    ManagedTrade t = save(2);
    plans.save(managed(t.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    price("97900");
    manager.onCandleClosed(candleEvent(candle(OPENED.plus(Duration.ofHours(1)), "98000", "97500")));

    manager.manageAll();
    manager.manageAll(); // the same candle trails once

    // 98,000 - 2 x 400.
    verify(exchange, times(1)).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97200"));
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.TRAILING);

    manager.onCandleClosed(candleEvent(candle(OPENED.plus(Duration.ofHours(2)), "97600", "97100")));
    manager.manageAll();

    verify(exchange, times(1)).editStopPrice(any(), anyLong(), any());
    assertThat(plans.rows.get(t.id()).stopNow()).isEqualByComparingTo("97200");
  }

  @Test
  void noTradeIsClosedBecauseTimePassed() {
    ManagedTrade t = save(4);
    price("96100");
    manager.manageAll();
    clock.set(OPENED.plus(Duration.ofDays(3)));

    manager.manageAll();

    verify(exchange, never()).placeOrder(any());
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.INITIAL);
  }

  @Test
  void anAdoptedStrategysTimeLimitIsIgnoredWhileTimeStopsAreOff() {
    plans.seeds.put(
        9L,
        new PlanSeed(
            Timeframe.H1, new BigDecimal("97500"), new BigDecimal("400"), BigDecimal.ZERO, 12));
    ManagedTrade t = save(4);
    price("97400");
    manager.manageAll();
    clock.set(OPENED.plus(Duration.ofHours(30)));

    manager.manageAll();

    assertThat(plans.rows.get(t.id()).timeStopAt()).isNull();
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void theTimeStopClosesATradeThatNeverReachedTarget1() {
    useTimeStops(24);
    ManagedTrade t = save(4);
    price("96100");
    manager.manageAll();
    clock.set(OPENED.plus(Duration.ofHours(24)));
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 4, "96100"));

    manager.manageAll();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange).placeOrder(sent.capture());
    assertThat(sent.getValue().clientOrderId()).isEqualTo("tmx-" + t.id());
    assertThat(sent.getValue().size()).isEqualTo(4);
    assertThat(sent.getValue().reduceOnly()).isTrue();
    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.stage()).isEqualTo(ManagementStage.EXITING);
    assertThat(m.exitReason()).isEqualTo(ExitReason.TIME_STOP);
    assertThat(m.hasPending()).isTrue();

    // Until reconciliation records the close, the filled closing order is not sent again.
    when(exchange.findOrder("tmx-" + t.id()))
        .thenReturn(Optional.of(filled("tmx-" + t.id(), 4, "96100")));
    manager.manageAll();
    manager.manageAll();
    verify(exchange, times(1)).placeOrder(any());
  }

  @Test
  void anOppositeSignalClosesTheTradeEarly() {
    ManagedTrade t = save(4);
    price("96300");
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 4, "96300"));
    manager.onSignalCreated(new SignalCreatedEvent(signal(Direction.SHORT)));

    manager.manageAll();

    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.EARLY_EXIT);
    verify(exchange).placeOrder(any());
  }

  @Test
  void aSignalInTheSameDirectionChangesNothing() {
    save(4);
    price("96300");
    manager.onSignalCreated(new SignalCreatedEvent(signal(Direction.LONG)));

    manager.manageAll();

    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void targetReductionTracksTheFinalCumulativeFillAfterAnOpenPartial() {
    ManagedTrade t = save(4);
    String cid = "tm1-" + t.id();
    price("97010");
    ExchangeOrder working =
        ExchangeOrder.basic(
            950,
            cid,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            2,
            1,
            null,
            OrderState.OPEN,
            OPENED);
    when(exchange.placeOrder(any())).thenReturn(working);
    when(exchange.findOrder(cid))
        .thenReturn(Optional.of(working))
        .thenReturn(Optional.of(filled(cid, 2, "97000")));

    manager.manageAll();
    manager.manageAll();
    manager.manageAll();

    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.openContracts()).isEqualTo(2);
    assertThat(m.partialContracts()).isEqualTo(2);
    assertThat(m.hasPending()).isFalse();
    verify(exchange, times(1)).placeOrder(any());
  }

  @Test
  void partialHistoryRecoversFillWhenDirectLookupIsEmpty() {
    ManagedTrade t = save(4);
    price("97010");
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("timeout"));
    manager.manageAll();
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.getOrderHistory(
            eq("BTCUSD"), org.mockito.ArgumentMatchers.argThat(from -> from.isBefore(OPENED))))
        .thenReturn(List.of(filled("tm1-999999", 1, "97000"), filled("tm1-" + t.id(), 2, "97000")));
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).openContracts()).isEqualTo(2);
    assertThat(plans.rows.get(t.id()).hasPending()).isFalse();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("96096"));
    verify(exchange).placeOrder(any());
  }

  @Test
  void ambiguousPartialCancellationWaitsForConfirmedQuantity() {
    ManagedTrade t = save(4);
    price("97010");
    String cid = "tm1-" + t.id();
    ExchangeOrder sparse =
        new ExchangeOrder(
            950,
            cid,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            2,
            0,
            null,
            OrderState.CANCELLED,
            OPENED,
            null,
            null,
            true,
            null);
    when(exchange.placeOrder(any())).thenReturn(sparse);
    when(exchange.findOrder(cid)).thenReturn(Optional.of(sparse));
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).openContracts()).isEqualTo(4);
    assertThat(plans.rows.get(t.id()).pendingClientId()).isEqualTo(cid);
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).openContracts()).isEqualTo(4);
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.getOrderHistory(eq("BTCUSD"), any()))
        .thenReturn(
            List.of(
                new ExchangeOrder(
                    950,
                    cid,
                    "BTCUSD",
                    OrderSide.SELL,
                    OrderType.MARKET,
                    2,
                    1,
                    null,
                    OrderState.CANCELLED,
                    OPENED,
                    d("97000"),
                    null,
                    true,
                    null)));
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).openContracts()).isEqualTo(3);
    assertThat(plans.rows.get(t.id()).hasPending()).isFalse();
    verify(exchange).placeOrder(any());
  }

  @Test
  void historyOnlyAmbiguousPartialSettlesByPosition() {
    ManagedTrade t = save(4);
    price("97010");
    String cid = "tm1-" + t.id();
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("timeout"));
    manager.manageAll();
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.getOrderHistory(eq("BTCUSD"), any()))
        .thenReturn(
            List.of(
                new ExchangeOrder(
                    950,
                    cid,
                    "BTCUSD",
                    OrderSide.SELL,
                    OrderType.MARKET,
                    2,
                    0,
                    null,
                    OrderState.CANCELLED,
                    OPENED,
                    null,
                    null,
                    true,
                    null)));
    when(exchange.getPositions())
        .thenReturn(List.of(new ai.tradepilot.common.domain.Position("BTCUSD", 3, null)));
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).hasPending()).isFalse();
    assertThat(plans.rows.get(t.id()).openContracts()).isEqualTo(3);
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("96096"));
    verify(exchange).placeOrder(any());
  }

  @Test
  void aPartialExitThatNeverTellsItsSizeIsSettledByThePosition() {
    ManagedTrade t = save(4);
    price("97010");
    String cid = "tm1-" + t.id();
    ExchangeOrder sparse =
        ExchangeOrder.basic(
            950,
            cid,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            2,
            0,
            null,
            OrderState.CANCELLED,
            OPENED);
    when(exchange.placeOrder(any())).thenReturn(sparse);
    when(exchange.findOrder(cid)).thenReturn(Optional.of(sparse));
    when(exchange.getPositions())
        .thenReturn(List.of(new ai.tradepilot.common.domain.Position("BTCUSD", 3, null)));
    manager.manageAll();
    manager.manageAll();
    assertThat(plans.rows.get(t.id()).hasPending()).isTrue();

    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    manager.manageAll();

    assertThat(plans.rows.get(t.id()).openContracts()).isEqualTo(3);
    assertThat(plans.rows.get(t.id()).hasPending()).isFalse();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("96096"));
    verify(exchange).placeOrder(any());
  }

  @Test
  void aLostPartialExitAnswerIsLookedUpThenTheStopMoves() {
    ManagedTrade t = save(4);
    price("97010");
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("timeout"));

    manager.manageAll();

    assertThat(plans.rows.get(t.id()).pendingKind()).isEqualTo(PendingKind.PARTIAL);
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());

    when(exchange.findOrder("tm1-" + t.id()))
        .thenReturn(Optional.of(filled("tm1-" + t.id(), 2, "97000")));
    manager.manageAll();

    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.hasPending()).isFalse();
    assertThat(m.openContracts()).isEqualTo(2);
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("96096"));
    verify(exchange, times(1)).placeOrder(any());
  }

  @Test
  void aRefusedCloseIsTriedThreeTimesThenLeftToTheExchangeStop() {
    ManagedTrade t = save(4);
    price("96100");
    when(exchange.placeOrder(any()))
        .thenThrow(new ExchangeRejectedException("no", "insufficient_margin"));

    manager.closeByHand(USER, t.id());
    manager.manageAll();
    manager.manageAll();
    manager.manageAll();

    verify(exchange, times(3)).placeOrder(any());
    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.stage()).isEqualTo(ManagementStage.INITIAL);
    assertThat(m.exitReason()).isNull();
  }

  @Test
  void cancelledCloseAfterLostAnswerRetriesOnlyTheUnfilledRemainder() {
    ManagedTrade t = save(4);
    String cid = "tmx-" + t.id();
    when(exchange.placeOrder(any()))
        .thenThrow(new IllegalStateException("timeout"))
        .thenReturn(filled(cid + "-2", 3, "96100"));
    when(exchange.findOrder(cid))
        .thenReturn(
            Optional.of(
                new ExchangeOrder(
                    950,
                    cid,
                    "BTCUSD",
                    OrderSide.SELL,
                    OrderType.MARKET,
                    4,
                    3,
                    null,
                    OrderState.CANCELLED,
                    OPENED,
                    new BigDecimal("96100"),
                    BigDecimal.ZERO,
                    true,
                    null)));

    manager.closeByHand(USER, t.id());
    manager.manageAll();
    manager.manageAll();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange, times(2)).placeOrder(sent.capture());
    OrderRequest retry = sent.getValue();
    assertThat(retry.size()).isEqualTo(3);
    assertThat(retry.reduceOnly()).isTrue();
    assertThat(retry.clientOrderId()).isEqualTo(cid + "-2");
    assertThat(plans.rows.get(t.id()).openContracts()).isEqualTo(3);
  }

  @Test
  void lostCloseWithEmptyLookupDoesNotDuplicateAnOrderStillOnTheBook() {
    ManagedTrade t = save(4);
    String cid = "tmx-" + t.id();
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("lost reply"));
    manager.closeByHand(USER, t.id());
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.findOrder(cid)).thenReturn(Optional.empty());
    ExchangeOrder active =
        ExchangeOrder.basic(
            950,
            cid,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            4,
            4,
            null,
            OrderState.OPEN,
            OPENED);
    when(exchange.getOpenOrders()).thenReturn(List.of(active));
    when(exchange.getPositions())
        .thenReturn(List.of(new ai.tradepilot.common.domain.Position("BTCUSD", 4, null)));

    manager.manageAll();
    manager.manageAll();

    verify(exchange, times(1)).placeOrder(any());
    assertThat(plans.rows.get(t.id()).pendingClientId()).isEqualTo(cid);
  }

  @Test
  void lostCloseWithEmptyLookupWaitsForReconciliationWhenFlat() {
    ManagedTrade t = save(4);
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("lost reply"));
    manager.closeByHand(USER, t.id());
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.findOrder(any())).thenReturn(Optional.empty());
    when(exchange.getPositions()).thenReturn(List.of());

    manager.manageAll();
    manager.manageAll();

    verify(exchange, times(1)).placeOrder(any());
  }

  @Test
  void sparseCancelledCloseRecoversOnlyTheRemainingPosition() {
    ManagedTrade t = save(4);
    String cid = "tmx-" + t.id();
    ExchangeOrder sparse =
        new ExchangeOrder(
            950,
            cid,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            4,
            0,
            null,
            OrderState.CANCELLED,
            OPENED,
            null,
            null,
            true,
            null);
    when(exchange.placeOrder(any())).thenReturn(sparse).thenReturn(filled(cid + "-2", 3, "96100"));
    when(exchange.findOrder(cid)).thenReturn(Optional.of(sparse));
    manager.closeByHand(USER, t.id());
    manager.manageAll();
    verify(exchange).placeOrder(any());
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.getPositions())
        .thenReturn(List.of(new ai.tradepilot.common.domain.Position("BTCUSD", 3, null)));
    manager.manageAll();
    manager.manageAll();
    verify(exchange)
        .placeOrder(
            argThat(o -> o.size() == 3 && o.reduceOnly() && o.clientOrderId().equals(cid + "-2")));
  }

  @Test
  void lostCloseOfAPositionThatShrankIsSentAgainForTheRest() {
    ManagedTrade t = save(4);
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("lost reply"));
    manager.closeByHand(USER, t.id());
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.findOrder(any())).thenReturn(Optional.empty());
    when(exchange.getPositions())
        .thenReturn(List.of(new ai.tradepilot.common.domain.Position("BTCUSD", 1, null)));

    manager.manageAll();
    manager.manageAll();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange, times(2)).placeOrder(sent.capture());
    assertThat(sent.getValue().size()).isEqualTo(1);
    assertThat(sent.getValue().reduceOnly()).isTrue();
  }

  @Test
  void lostCloseRetriesOnlyAfterSuccessfulReadsConfirmTheOriginalPositionRemains() {
    ManagedTrade t = save(4);
    String cid = "tmx-" + t.id();
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("timeout"));
    manager.closeByHand(USER, t.id());
    clock.set(OPENED.plus(Duration.ofMinutes(4)));
    when(exchange.findOrder(cid)).thenReturn(Optional.empty());
    when(exchange.getPositions())
        .thenThrow(new IllegalStateException("offline"))
        .thenReturn(List.of(new ai.tradepilot.common.domain.Position("BTCUSD", 4, null)));

    manager.manageAll();
    assertThat(plans.rows.get(t.id()).pendingClientId()).isEqualTo(cid);
    manager.manageAll();
    manager.manageAll();

    verify(exchange, times(2)).placeOrder(any());
    assertThat(plans.rows.get(t.id()).pendingClientId()).isEqualTo(cid + "-2");
  }

  @Test
  void breakEvenMovesBothRemainingStopLegs() {
    ManagedTrade t = save(4);
    price("97010");
    when(exchange.placeOrder(any())).thenReturn(filled("tm1-" + t.id(), 2, "97005"));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLeg(801L), stopLeg(802L)));
    manager.manageAll();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(801L), atPrice("96096"));
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(802L), atPrice("96096"));
  }

  @Test
  void aRefusedStopLegDoesNotKeepTheOtherBehind() {
    ManagedTrade t = save(4);
    price("97010");
    when(exchange.placeOrder(any())).thenReturn(filled("tm1-" + t.id(), 2, "97005"));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLeg(801L), stopLeg(802L)));
    when(exchange.editStopPrice(any(), eq(801L), any()))
        .thenThrow(new ExchangeRejectedException("no change", "bad_request"));

    manager.manageAll();

    verify(exchange).editStopPrice(eq("BTCUSD"), eq(802L), atPrice("96096"));
    assertThat(plans.rows.get(t.id()).stopNow()).isEqualByComparingTo("96096");
  }

  @Test
  void anUnansweredStopLegIsTriedAgainAfterTheOtherMoved() {
    ManagedTrade t = save(4);
    price("97010");
    when(exchange.placeOrder(any())).thenReturn(filled("tm1-" + t.id(), 2, "97005"));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopLeg(801L), stopLeg(802L)));
    when(exchange.editStopPrice(any(), eq(801L), any()))
        .thenThrow(new IllegalStateException("timeout"))
        .thenReturn(stopOrder());

    manager.manageAll();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(802L), atPrice("96096"));
    assertThat(plans.rows.get(t.id()).stopNow()).isNotEqualByComparingTo("96096");

    manager.manageAll();
    assertThat(plans.rows.get(t.id()).stopNow()).isEqualByComparingTo("96096");
  }

  private static ExchangeOrder stopLeg(long id) {
    return new ExchangeOrder(
        id,
        null,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        1,
        1,
        null,
        OrderState.PENDING,
        OPENED,
        null,
        null,
        true,
        StopKind.STOP_LOSS);
  }

  @Test
  void manualRetryDoesNotReuseTheCancelledCloseId() {
    ManagedTrade t = save(4);
    String cid = "tmx-" + t.id();
    when(exchange.placeOrder(any()))
        .thenReturn(
            new ExchangeOrder(
                950,
                cid,
                "BTCUSD",
                OrderSide.SELL,
                OrderType.MARKET,
                4,
                3,
                null,
                OrderState.CANCELLED,
                OPENED,
                d("96100"),
                BigDecimal.ZERO,
                true,
                null))
        .thenThrow(new IllegalStateException("timeout"));
    manager.closeByHand(USER, t.id());
    manager.closeByHand(USER, t.id());
    assertThat(plans.rows.get(t.id()).pendingClientId()).isEqualTo(cid + "-2");
    verify(exchange)
        .placeOrder(argThat(o -> o.clientOrderId().equals(cid + "-2") && o.size() == 3));
  }

  @Test
  void manualRestartAfterExhaustionHasFreshIdsAndBoundedRetries() {
    ManagedTrade t = save(4);
    price("96100");
    when(exchange.placeOrder(any()))
        .thenThrow(new ExchangeRejectedException("no", "insufficient_margin"));
    for (int i = 0; i < 2; i++) {
      manager.closeByHand(USER, t.id());
      for (int j = 0; j < 4; j++) manager.manageAll();
    }
    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange, times(6)).placeOrder(sent.capture());
    assertThat(sent.getAllValues()).extracting(OrderRequest::clientOrderId).doesNotHaveDuplicates();
  }

  @Test
  void closingByHandSendsAMarketClose() {
    ManagedTrade t = save(4);
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 4, "96100"));

    String answer = manager.closeByHand(USER, t.id());

    assertThat(answer).contains("market order");
    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.MANUAL);
    assertThat(manager.closeByHand(USER, t.id())).contains("already being closed");
    verify(exchange, times(1)).placeOrder(any());
  }

  private static ExchangeOrder cancelledEntry(long remaining) {
    return new ExchangeOrder(
        777,
        null,
        "BTCUSD",
        OrderSide.BUY,
        OrderType.LIMIT,
        4,
        remaining,
        d("96000"),
        OrderState.CANCELLED,
        OPENED,
        null,
        null,
        false,
        null);
  }

  @Test
  void manualCancelDoesNotConfirmFlatWhenOneContractFilled() {
    ManagedTrade t = trades.insert(trade(TradeStatus.WAITING_FOR_ENTRY, 4)).orElseThrow();
    trades.update(t.withExchangeOrderId(777, OPENED));
    when(exchange.cancelOrder("BTCUSD", 777)).thenReturn(cancelledEntry(3));
    assertThatThrownBy(() -> manager.closeByHand(USER, t.id()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("filled");
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void aCancelReplyWithoutAnUnfilledSizeIsLookedUp() {
    ManagedTrade t = trades.insert(trade(TradeStatus.WAITING_FOR_ENTRY, 4)).orElseThrow();
    trades.update(t.withExchangeOrderId(777, OPENED));
    when(exchange.cancelOrder("BTCUSD", 777)).thenReturn(cancelledEntry(0));
    when(exchange.findOrder(t.clientOrderId()))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(cancelledEntry(4)));

    assertThatThrownBy(() -> manager.closeByHand(USER, t.id()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("did not confirm");
    assertThat(manager.closeByHand(USER, t.id())).contains("cancelled");
  }

  @Test
  void closingAWaitingEntryCancelsIt() {
    when(exchange.cancelOrder("BTCUSD", 777)).thenReturn(cancelledEntry(4));
    ManagedTrade t = trades.insert(trade(TradeStatus.WAITING_FOR_ENTRY, 4)).orElseThrow();
    t = t.withExchangeOrderId(777, OPENED);
    trades.update(t);

    manager.closeByHand(USER, t.id());

    verify(exchange).cancelOrder("BTCUSD", 777);
  }

  /** ADR-0173: the sideways trial's trade makes room, once. */
  @Test
  void theTrialsTradeIsClosedToMakeRoom() {
    plans.seeds.put(9L, trialSeed());
    ManagedTrade t = save(1);
    price("96200");
    when(exchange.placeOrder(any())).thenReturn(filled("tm1-" + t.id(), 1, "96200"));

    assertThat(manager.endTrialTrade(USER, "BTCUSD")).isTrue();
    assertThat(manager.endTrialTrade(USER, "BTCUSD")).as("already closing").isTrue();

    verify(exchange, times(1))
        .placeOrder(argThat(o -> o.side() == OrderSide.SELL && o.size() == 1));
    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.MADE_WAY);
  }

  @Test
  void theTrialsWaitingEntryIsCancelledToMakeRoom() {
    when(exchange.cancelOrder("BTCUSD", 777)).thenReturn(cancelledEntry(4));
    plans.seeds.put(9L, trialSeed());
    ManagedTrade t = trades.insert(trade(TradeStatus.WAITING_FOR_ENTRY, 1)).orElseThrow();
    trades.update(t.withExchangeOrderId(777, OPENED));

    assertThat(manager.endTrialTrade(USER, "BTCUSD")).isTrue();

    verify(exchange).cancelOrder("BTCUSD", 777);
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void anyOtherTradeOrAccountOrMarketNeverMakesRoom() {
    save(4);
    assertThat(manager.endTrialTrade(USER, "BTCUSD")).as("not the trial's").isFalse();
    plans.seeds.put(9L, trialSeed());
    assertThat(manager.endTrialTrade(UUID.randomUUID(), "BTCUSD")).isFalse();
    assertThat(manager.endTrialTrade(USER, "XAUTUSD")).isFalse();
    verify(exchange, never()).placeOrder(any());
  }

  /** The plan of a sideways trial trade. */
  private static PlanSeed trialSeed() {
    return new PlanSeed(
        Timeframe.M15,
        new BigDecimal("97000"),
        new BigDecimal("400"),
        null,
        null,
        new BigDecimal("96000"),
        null,
        ExitPlan.RANGE_TRIAL);
  }

  @Test
  void onlyTheOwnerCanCloseAndOnlyLiveTrades() {
    ManagedTrade t = save(4);
    assertThatThrownBy(() -> manager.closeByHand(UUID.randomUUID(), t.id()))
        .isInstanceOf(NoSuchElementException.class);
    trades.update(t.withStatus(TradeStatus.CLOSED, null, OPENED));
    assertThatThrownBy(() -> manager.closeByHand(USER, t.id()))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aShortTradeMovesItsStopDown() {
    ManagedTrade t =
        trades
            .insert(
                new ManagedTrade(
                    null,
                    2,
                    10,
                    USER,
                    "BTCUSD",
                    Direction.SHORT,
                    TradeStatus.WAITING_FOR_ENTRY,
                    "tp-2",
                    778L,
                    1,
                    0,
                    new BigDecimal("0.001"),
                    new BigDecimal("96000"),
                    new BigDecimal("97000"),
                    new BigDecimal("93000"),
                    null,
                    null,
                    null,
                    null,
                    new BigDecimal("0.5"),
                    null,
                    null,
                    null,
                    null,
                    OPENED,
                    OPENED,
                    null,
                    null,
                    OPENED))
            .orElseThrow();
    t = t.opened(1, new BigDecimal("96000"), OPENED);
    trades.update(t);
    plans.seeds.put(
        10L, new PlanSeed(Timeframe.M15, new BigDecimal("95000"), new BigDecimal("200")));
    when(exchange.getOpenOrders()).thenReturn(List.of(stopOrder(OrderSide.BUY)));
    price("94990");

    manager.manageAll();

    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("95904"));
    assertThat(plans.rows.get(t.id()).timeStopAt()).isNull();
  }

  @Test
  void anAdoptedStrategyWithoutBreakEvenKeepsItsStopAndTargetUntilItsTimeLimit() {
    useTimeStops(24);
    // Strategy: 1,000-point stop, no break-even, closed after 12 one-hour candles (ADR-0031).
    plans.seeds.put(
        9L,
        new PlanSeed(
            Timeframe.H1, new BigDecimal("97500"), new BigDecimal("400"), BigDecimal.ZERO, 12));
    ManagedTrade t = save(4);
    price("97400");
    manager.onSignalCreated(new SignalCreatedEvent(signal(Direction.SHORT)));

    manager.manageAll();

    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.plan()).isEqualTo(ExitPlan.FIXED);
    assertThat(m.timeStopAt()).isEqualTo(OPENED.plus(Duration.ofHours(12)));
    // Far past 1R, and an opposite signal came: no partial exit, no stop move, no early exit.
    verify(exchange, never()).placeOrder(any());
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());

    clock.set(OPENED.plus(Duration.ofHours(12)));
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 4, "97400"));
    manager.manageAll();

    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.TIME_STOP);
    verify(exchange).placeOrder(argThat(o -> o.size() == 4 && o.reduceOnly()));
  }

  /** ADR-0146: time stops are off here, and the sideways trial still ends after a day. */
  @Test
  void aSidewaysTrialTradeIsLeftAloneAndClosedAfterADay() {
    BigDecimal target = new BigDecimal("98000");
    plans.seeds.put(
        9L,
        new PlanSeed(Timeframe.M15, target, null, null, null, null, target, ExitPlan.RANGE_TRIAL));
    ManagedTrade t = save(1);
    price("97900");
    manager.manageAll();

    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.plan()).isEqualTo(ExitPlan.RANGE_TRIAL);
    assertThat(m.timeStopAt()).isEqualTo(OPENED.plus(Duration.ofHours(24)));
    verify(exchange, never()).placeOrder(any());
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());

    clock.set(OPENED.plus(Duration.ofHours(24)));
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 1, "97900"));
    manager.manageAll();

    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.TIME_STOP);
  }

  /** ADR-0168: a news trade ends after two hours, also while time stops are off. */
  @Test
  void aNewsTradeIsLeftAloneAndClosedAfterTwoHours() {
    BigDecimal target = new BigDecimal("98000");
    plans.seeds.put(
        9L,
        new PlanSeed(
            Timeframe.M1, target, null, null, null, null, target, ExitPlan.NEWS_FIRST_MOVE));
    ManagedTrade t = save(1);
    price("97900");
    manager.manageAll();

    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.plan()).isEqualTo(ExitPlan.NEWS_FIRST_MOVE);
    assertThat(m.timeStopAt()).isEqualTo(OPENED.plus(Duration.ofHours(2)));
    verify(exchange, never()).placeOrder(any());
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());

    clock.set(OPENED.plus(Duration.ofHours(2)));
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 1, "97900"));
    manager.manageAll();

    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.TIME_STOP);
  }

  /** ADR-0209: gold's night return ends after 35 minutes, also while time stops are off. */
  @Test
  void aGoldNightReturnIsClosedAfter35Minutes() {
    BigDecimal target = d("98000");
    plans.seeds.put(
        9L,
        new PlanSeed(
            Timeframe.M1, target, null, null, null, null, target, ExitPlan.GOLD_NIGHT_RETURN));
    ManagedTrade t = save(1);
    price("97900");
    clock.set(OPENED.plus(Duration.ofMinutes(35)).minusSeconds(1));
    manager.manageAll();
    verify(exchange, never()).placeOrder(any());

    clock.set(OPENED.plus(Duration.ofMinutes(35)));
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 1, "97900"));
    manager.manageAll();

    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.TIME_STOP);
  }

  @Test
  void newsDeadlineClosesWithoutMarketQuote() {
    BigDecimal target = d("98000");
    plans.seeds.put(
        9L,
        new PlanSeed(
            Timeframe.M1, target, null, null, null, null, target, ExitPlan.NEWS_FIRST_MOVE));
    ManagedTrade t = save(1);
    clock.set(OPENED.plus(Duration.ofHours(2)).minusSeconds(1));
    manager.manageAll();
    verify(exchange, never()).placeOrder(any());
    clock.set(OPENED.plus(Duration.ofHours(2)));
    when(exchange.placeOrder(any())).thenReturn(filled("tmx-" + t.id(), 1, "97900"));
    manager.manageAll();
    manager.manageAll();
    verify(exchange)
        .placeOrder(argThat(o -> o.reduceOnly() && o.size() == 1 && o.side() == OrderSide.SELL));
    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.TIME_STOP);
  }

  @Test
  void anAdoptedStrategyMovesItsStopToTheExactEntryAtItsTrigger() {
    // Break-even at 1R: entry 96,000, stop 95,000, so the trigger is 97,000.
    plans.seeds.put(
        9L,
        new PlanSeed(
            Timeframe.H1, new BigDecimal("98000"), new BigDecimal("400"), BigDecimal.ONE, 24));
    ManagedTrade t = save(4);
    price("96900");
    manager.manageAll();
    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.plan()).isEqualTo(ExitPlan.FIXED_BREAK_EVEN);
    assertThat(m.target1()).isEqualByComparingTo("97000");
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());

    price("97010");
    manager.manageAll();

    verify(exchange, never()).placeOrder(any());
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("96000"));
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.BREAK_EVEN);

    // Later candles never trail the stop.
    Candle later = candle(OPENED.plus(Duration.ofHours(2)), "97900", "97000");
    manager.onCandleClosed(candleEvent(later));
    price("97850");
    manager.manageAll();
    verify(exchange, times(1)).editStopPrice(any(), anyLong(), any());
  }

  @Test
  void target2BanksASecondPartAndLocksTheStopInProfit() {
    plans.seeds.put(9L, seedWithTarget2("98000"));
    ManagedTrade t = save(4);
    when(exchange.placeOrder(any()))
        .thenReturn(filled("tm1-" + t.id(), 2, "97005"))
        .thenReturn(filled("tm2-" + t.id(), 1, "98005"));
    price("97010");
    manager.manageAll();
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());

    price("98010");
    manager.manageAll();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange, times(2)).placeOrder(sent.capture());
    OrderRequest second = sent.getAllValues().get(1);
    assertThat(second.clientOrderId()).isEqualTo("tm2-" + t.id());
    assertThat(second.size()).isEqualTo(1);
    assertThat(second.reduceOnly()).isTrue();
    // Tighter of target 1 (97,000) and 1 ATR behind the best price (98,010 - 400).
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97610"));
    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.stage()).isEqualTo(ManagementStage.SECURED);
    assertThat(m.target2Reached()).isTrue();
    assertThat(m.openContracts()).isEqualTo(1);
    assertThat(m.partialContracts()).isEqualTo(3);
    assertThat(trades.events)
        .extracting(e -> e.detail())
        .anyMatch(n -> n.startsWith("Target 2: took 1 of 2 contracts off"));
  }

  @Test
  void afterTarget2TheStopTrailsCloserAndNeverBelowTarget1() {
    useAtrTrailOnly();
    plans.seeds.put(9L, seedWithTarget2("98000"));
    ManagedTrade t = save(4);
    plans.save(managed(t.id(), ManagementStage.SECURED, "97000", 1).withTarget2Hit(OPENED));
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());
    price("98400");
    manager.onCandleClosed(candleEvent(candle(OPENED.plus(Duration.ofHours(1)), "98500", "98100")));

    manager.manageAll();

    // 98,500 - 1 x 400, not the 2 ATRs used before target 2.
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("98100"));
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.SECURED);
  }

  @Test
  void afterTarget1TheStopFollowsEachNewFiveMinuteSwingLow() {
    ManagedTrade t = save(2);
    plans.save(managedOn(Timeframe.M5, t.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());
    price("97900");
    // Lows 97500, 97400, 97300 (swing), 97450, 97600; later a higher swing at 97550.
    fiveMinute(0, "97700", "97500");
    fiveMinute(1, "97650", "97400");
    fiveMinute(2, "97600", "97300");
    fiveMinute(3, "97800", "97450");
    fiveMinute(4, "97950", "97600");

    manager.manageAll();

    // Under the 97,300 swing low by 0.1 x 400.
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97260"));
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.TRAILING);
    assertThat(trades.events)
        .extracting(e -> e.detail())
        .anySatisfy(d -> assertThat(d).startsWith("Stop moved under the last 5m swing low"));

    fiveMinute(5, "98100", "97700");
    fiveMinute(6, "97950", "97550");
    fiveMinute(7, "98200", "97700");
    fiveMinute(8, "98300", "97800");
    manager.manageAll();

    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97510"));
  }

  @Test
  void aSwingTradeTrailsUnderHourlySwingsNotFiveMinuteOnes() {
    ManagedTrade t = save(2);
    plans.save(managedOn(Timeframe.H1, t.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());
    price("97900");
    // A 5 minute swing low at 97,300 would pull the stop up close; a swing trade ignores it.
    swingBarsOn(Timeframe.M5, 5);

    manager.manageAll();

    verify(exchange, never()).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97260"));

    // The same shape on hourly candles is the swing trade's own chart: under it by 0.1 x 400.
    swingBarsOn(Timeframe.H1, 60);
    manager.manageAll();

    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97260"));
    assertThat(trades.events)
        .extracting(e -> e.detail())
        .anySatisfy(d -> assertThat(d).startsWith("Stop moved under the last 1h swing low"));
  }

  /** Lows 97500, 97400, 97300 (the swing), 97450, 97600 on one chart. */
  private void swingBarsOn(Timeframe chart, int minutes) {
    String[][] bars = {
      {"97700", "97500"},
      {"97650", "97400"},
      {"97600", "97300"},
      {"97800", "97450"},
      {"97950", "97600"}
    };
    for (int n = 0; n < bars.length; n++) {
      manager.onCandleClosed(
          candleEvent(
              new Candle(
                  "BTCUSD",
                  chart,
                  OPENED.plus(Duration.ofMinutes((long) minutes * (n + 1))),
                  new BigDecimal(bars[n][1]),
                  new BigDecimal(bars[n][0]),
                  new BigDecimal(bars[n][1]),
                  new BigDecimal(bars[n][0]),
                  BigDecimal.ONE)));
    }
  }

  @Test
  void withoutASwingYetTheStopKeepsTheAtrTrail() {
    ManagedTrade t = save(2);
    plans.save(managedOn(Timeframe.M5, t.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());
    price("97900");
    // Rising lows: no swing low is confirmed.
    fiveMinute(0, "97700", "97400");
    fiveMinute(1, "97800", "97500");
    fiveMinute(2, "98000", "97600");

    manager.manageAll();

    // 98,000 - 2 x 400.
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97200"));
  }

  @Test
  void aShortFollowsSwingHighs() {
    List<Candle> candles =
        List.of(
            new Candle(
                "BTCUSD", Timeframe.M5, OPENED, d("100"), d("101"), d("99"), d("100"), d("1")),
            new Candle(
                "BTCUSD",
                Timeframe.M5,
                OPENED.plusSeconds(300),
                d("100"),
                d("103"),
                d("99"),
                d("100"),
                d("1")),
            new Candle(
                "BTCUSD",
                Timeframe.M5,
                OPENED.plusSeconds(600),
                d("100"),
                d("102"),
                d("98"),
                d("99"),
                d("1")));

    assertThat(StopRules.swingStop(Direction.SHORT, candles, 1, d("0.4"), d("0.5")))
        .isEqualByComparingTo("103.5");
    assertThat(StopRules.swingStop(Direction.LONG, candles, 1, d("0.4"), d("0.5"))).isNull();
  }

  @Test
  void aLostSecondPartialAnswerIsLookedUpThenTheStopIsLocked() {
    ManagedTrade t = save(4);
    TradeManagement m = managed(t.id(), ManagementStage.BREAK_EVEN, "96096", 2);
    plans.save(withTarget2(m, "98000"));
    when(exchange.placeOrder(any())).thenThrow(new IllegalStateException("timeout"));
    price("98010");

    manager.manageAll();

    assertThat(plans.rows.get(t.id()).pendingKind()).isEqualTo(PendingKind.PARTIAL2);
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());

    when(exchange.findOrder("tm2-" + t.id()))
        .thenReturn(Optional.of(filled("tm2-" + t.id(), 1, "98000")));
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());
    manager.manageAll();

    TradeManagement after = plans.rows.get(t.id());
    assertThat(after.hasPending()).isFalse();
    assertThat(after.openContracts()).isEqualTo(1);
    assertThat(after.stage()).isEqualTo(ManagementStage.SECURED);
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97610"));
  }

  @Test
  void aTarget2ThatIsNotPastTarget1IsIgnored() {
    plans.seeds.put(9L, seedWithTarget2("96500"));
    ManagedTrade t = save(4);
    price("96200");

    manager.manageAll();

    assertThat(plans.rows.get(t.id()).hasTarget2()).isFalse();
  }

  /** The standard seed with a second target. */
  private static PlanSeed seedWithTarget2(String target2) {
    return new PlanSeed(
        Timeframe.H1,
        new BigDecimal("97000"),
        new BigDecimal("400"),
        null,
        null,
        null,
        new BigDecimal(target2));
  }

  /** A copy of the manager's state with a second target. */
  private static TradeManagement withTarget2(TradeManagement m, String target2) {
    return new TradeManagement(
        m.tradeId(),
        m.timeframe(),
        m.target1(),
        new BigDecimal(target2),
        m.atr(),
        m.plan(),
        m.stage(),
        m.stopNow(),
        m.openContracts(),
        m.bestPrice(),
        m.partialContracts(),
        m.target1HitAt(),
        m.target2HitAt(),
        m.timeStopAt(),
        m.pendingClientId(),
        m.pendingKind(),
        m.pendingSince(),
        m.exitReason(),
        m.exitAttempts(),
        m.updatedAt());
  }

  /** Matches a price by value, whatever its scale. */
  private static BigDecimal atPrice(String value) {
    BigDecimal want = new BigDecimal(value);
    return argThat(p -> p != null && p.compareTo(want) == 0);
  }

  /** Saves an open long trade of the given size. */
  private ManagedTrade save(long contracts) {
    ManagedTrade t = trades.insert(trade(TradeStatus.WAITING_FOR_ENTRY, contracts)).orElseThrow();
    ManagedTrade open = t.opened(contracts, new BigDecimal("96000"), OPENED);
    trades.update(open);
    return open;
  }

  private static ManagedTrade trade(TradeStatus status, long contracts) {
    return new ManagedTrade(
        null,
        1,
        9,
        USER,
        "BTCUSD",
        Direction.LONG,
        status,
        "tp-1",
        null,
        contracts,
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
        null,
        null,
        null,
        null,
        OPENED,
        OPENED,
        null,
        null,
        OPENED);
  }

  private TradeManagement managed(long id, ManagementStage stage, String stop, long open) {
    return managedOn(Timeframe.H1, id, stage, stop, open);
  }

  /** A managed trade on a given chart: 5 minutes for a scalp, 1 hour for a swing (ADR-0114). */
  private TradeManagement managedOn(
      Timeframe chart, long id, ManagementStage stage, String stop, long open) {
    return new TradeManagement(
        id,
        chart,
        new BigDecimal("97000"),
        null,
        new BigDecimal("400"),
        ExitPlan.STANDARD,
        stage,
        new BigDecimal(stop),
        open,
        new BigDecimal("97000"),
        4 - open,
        OPENED,
        null,
        OPENED.plus(Duration.ofHours(24)),
        null,
        null,
        null,
        null,
        0,
        OPENED);
  }

  private void price(String mark) {
    prices.onTicker(
        new TickerUpdatedEvent(
            new Ticker(
                "BTCUSD",
                new BigDecimal(mark),
                new BigDecimal(mark),
                null,
                null,
                null,
                clock.instant())));
  }

  /** Switches time stops on with this many candles, as before ADR-0116. */
  private void useTimeStops(int bars) {
    TradeManagerSettings d = TradeManagerSettings.defaults();
    manager =
        new TradeManager(
            exchange,
            trades,
            plans,
            prices,
            new TradeLock(),
            new TradeManagerSettings(
                d.enabled(),
                d.partialFraction(),
                d.breakEvenBufferPct(),
                d.trailAtrMultiple(),
                d.minStopGapAtr(),
                bars,
                d.maxExitAttempts(),
                d.pendingGiveUpAfter(),
                d.target2Fraction(),
                d.securedTrailAtrMultiple(),
                d.swingTrail(),
                d.swingTimeframe(),
                d.swingStrength(),
                d.swingBufferAtr(),
                d.swingLookback()),
            clock,
            ExchangeOwner.of(USER));
  }

  /** Switches the manager to the ATR trail only, as before ADR-0073. */
  private void useAtrTrailOnly() {
    TradeManagerSettings d = TradeManagerSettings.defaults();
    manager =
        new TradeManager(
            exchange,
            trades,
            plans,
            prices,
            new TradeLock(),
            new TradeManagerSettings(
                d.enabled(),
                d.partialFraction(),
                d.breakEvenBufferPct(),
                d.trailAtrMultiple(),
                d.minStopGapAtr(),
                d.timeStopBars(),
                d.maxExitAttempts(),
                d.pendingGiveUpAfter(),
                d.target2Fraction(),
                d.securedTrailAtrMultiple()),
            clock,
            ExchangeOwner.of(USER));
  }

  /** Closes the n-th 5 minute candle after the entry. */
  private void fiveMinute(int n, String high, String low) {
    manager.onCandleClosed(
        candleEvent(
            new Candle(
                "BTCUSD",
                Timeframe.M5,
                OPENED.plus(Duration.ofMinutes(5L * (n + 1))),
                new BigDecimal(low),
                new BigDecimal(high),
                new BigDecimal(low),
                new BigDecimal(high),
                BigDecimal.ONE)));
  }

  private static BigDecimal d(String v) {
    return new BigDecimal(v);
  }

  private static Candle candle(Instant open, String high, String low) {
    return new Candle(
        "BTCUSD",
        Timeframe.H1,
        open,
        new BigDecimal(low),
        new BigDecimal(high),
        new BigDecimal(low),
        new BigDecimal(high),
        BigDecimal.ONE);
  }

  private static CandleClosedEvent candleEvent(Candle c) {
    return new CandleClosedEvent(c, c.openTime());
  }

  private Decision signal(Direction direction) {
    Decision d = mock(Decision.class);
    TradeSignal s = mock(TradeSignal.class);
    when(s.direction()).thenReturn(direction);
    when(d.signal()).thenReturn(s);
    when(d.symbol()).thenReturn("BTCUSD");
    when(d.decidedAt()).thenReturn(clock.instant());
    return d;
  }

  private static ExchangeOrder filled(String cid, long size, String price) {
    return new ExchangeOrder(
        950,
        cid,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        size,
        0,
        null,
        OrderState.FILLED,
        OPENED,
        new BigDecimal(price),
        BigDecimal.ZERO,
        true,
        null);
  }

  private static ExchangeOrder stopOrder() {
    return stopOrder(OrderSide.SELL);
  }

  private static ExchangeOrder stopOrder(OrderSide side) {
    return new ExchangeOrder(
        STOP_ORDER,
        null,
        "BTCUSD",
        side,
        OrderType.MARKET,
        4,
        4,
        null,
        OrderState.PENDING,
        OPENED,
        null,
        null,
        true,
        StopKind.STOP_LOSS);
  }

  /** A clock tests can move. */
  static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void set(Instant instant) {
      now = instant;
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
  void repeatedAndReorderedSwingBarsProduceOnlyOneTightening() {
    ManagedTrade t = save(2);
    plans.save(managedOn(Timeframe.M5, t.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());
    price("97900");
    fiveMinute(0, "97700", "97500");
    fiveMinute(2, "97600", "97300");
    fiveMinute(1, "97650", "97400");
    fiveMinute(2, "97600", "97300");
    fiveMinute(3, "97800", "97450");
    fiveMinute(4, "97950", "97600");
    manager.manageAll();
    fiveMinute(4, "97950", "97600");
    manager.manageAll();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97260"));
  }

  private static Candle sessionBar(int index, int open, int high, int low, int close) {
    return new Candle(
        "BTCUSD",
        Timeframe.M5,
        OPENED.minusSeconds(1200).plusSeconds(index * 300L),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.TEN);
  }

  @Test
  void openingReadThroughRiskToPartialSwingAndManualExit() {
    var setup =
        OpeningRangeReader.read(
                "Synthetic session",
                OPENED.minusSeconds(1200),
                List.of(
                    sessionBar(0, 94500, 95500, 94000, 95000),
                    sessionBar(1, 95000, 95200, 94500, 94800),
                    sessionBar(2, 94800, 95200, 94100, 95000)),
                List.of(sessionBar(3, 95000, 96100, 94900, 96000)),
                OpeningBellSettings.defaults())
            .orElseThrow();
    // A deterministic AI stand-in approves the direction and chooses the fixture's trade levels.
    var engine = mock(DisciplineEngine.class);
    var state = mock(DisciplineStatus.class);
    when(engine.evaluate(USER)).thenReturn(state);
    when(state.active()).thenReturn(true);
    when(state.state()).thenReturn(DisciplineState.ACTIVE);
    when(state.settings()).thenReturn(DisciplineSettings.defaults());
    when(state.sizeCut()).thenReturn(new SizeCut(BigDecimal.ONE, new BigDecimal("3")));
    var watchdog = mock(LatencyWatchdog.class);
    when(watchdog.lastTickAge("BTCUSD")).thenReturn(Duration.ZERO);
    var gate =
        new PreTradeGate(
            engine, mock(TradeLedger.class), watchdog, DisciplineProperties.defaults(), clock);
    var verdict =
        gate.check(
            USER,
            new PreTradeRequest(
                "BTCUSD", setup.direction(), 90, setup.at(), new BigDecimal("0.5")));
    assertThat(verdict.allowed()).isTrue();
    // A scalp: managed on 5 minute candles, so it trails under 5 minute swings.
    plans.seeds.put(9L, new PlanSeed(Timeframe.M5, new BigDecimal("97000"), new BigDecimal("400")));
    var trade = save(4);
    assertThat(trade.direction()).isEqualTo(setup.direction());
    assertThat(trade.plannedEntry()).isEqualByComparingTo(setup.entry());
    assertThat(trade.riskPct()).isEqualByComparingTo(verdict.allowedRiskPct());
    price("97010");
    when(exchange.placeOrder(any()))
        .thenReturn(filled("tm1-" + trade.id(), 2, "97005"))
        .thenReturn(filled("tmx-" + trade.id(), 2, "97900"));
    when(exchange.editStopPrice(any(), anyLong(), any())).thenReturn(stopOrder());
    manager.manageAll();
    assertThat(plans.rows.get(trade.id()).openContracts()).isEqualTo(2);
    price("97900");
    swingBars();
    manager.manageAll();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97260"));
    manager.closeByHand(USER, trade.id());
    assertThat(plans.rows.get(trade.id()).exitReason()).isEqualTo(ExitReason.MANUAL);
  }

  private void swingBars() {
    fiveMinute(0, "97700", "97500");
    fiveMinute(1, "97650", "97400");
    fiveMinute(2, "97600", "97300");
    fiveMinute(3, "97800", "97450");
    fiveMinute(4, "97950", "97600");
  }

  @Test
  void panicWhileSwingEditIsPending() throws Exception {
    var trade = save(2);
    plans.save(managedOn(Timeframe.M5, trade.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    price("97900");
    swingBars();
    var editing = new java.util.concurrent.CountDownLatch(1);
    var release = new java.util.concurrent.CountDownLatch(1);
    when(exchange.editStopPrice(any(), anyLong(), any()))
        .thenAnswer(i -> {
          editing.countDown();
          release.await(10, java.util.concurrent.TimeUnit.SECONDS);
          throw new ExchangeRejectedException("gone", "cancelled");
        });
    var engine = mock(DisciplineEngine.class);
    var repository = mock(DisciplineRepository.class);
    var panic =
        new KillSwitch(
            engine,
            repository,
            exchange,
            DisciplineProperties.defaults(),
            clock,
            ExchangeOwner.of(USER),
            new KillGate(engine, clock));
    try (var pool = java.util.concurrent.Executors.newSingleThreadExecutor()) {
      var task = pool.submit(manager::manageAll);
      try {
        assertThat(editing.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        when(exchange.getOpenOrders()).thenReturn(List.of(stopOrder())).thenReturn(List.of());
        when(exchange.getPositions())
            .thenReturn(
                List.of(
                    new ai.tradepilot.common.domain.Position("BTCUSD", 2, new BigDecimal("96000"))))
            .thenReturn(List.of());
        assertThat(panic.kill(USER).failures()).isEmpty();
        verify(exchange).cancelOrder("BTCUSD", STOP_ORDER);
      } finally {
        release.countDown();
      }
      task.get(5, java.util.concurrent.TimeUnit.SECONDS);
      assertThat(plans.rows.get(trade.id()).stopNow()).isEqualByComparingTo("96096");
    }
  }

  /** A missing 5m bar next to a pivot (feed gap) means the swing is not trusted (ADR-0075). */
  @Test
  void aFeedGapNextToThePivotIsNotASwing() {
    var bars =
        List.of(
            sessionBar(0, 100, 110, 90, 100),
            sessionBar(1, 100, 111, 89, 100),
            sessionBar(2, 100, 112, 88, 100),
            sessionBar(4, 100, 111, 89, 100),
            sessionBar(5, 100, 110, 90, 100));
    var tick = new BigDecimal("0.5");
    var buffer = new BigDecimal("0.11");
    for (Direction d : Direction.values()) {
      assertThat(StopRules.swingStop(d, bars, 2, buffer, tick)).isNull();
    }
  }

  @Test
  void swingNeedsBothRightNeighboursAndRoundsAwayFromThePivot() {
    var bars =
        List.of(
            sessionBar(0, 100, 110, 90, 100),
            sessionBar(1, 100, 111, 89, 100),
            sessionBar(2, 100, 112, 88, 100),
            sessionBar(3, 100, 111, 89, 100),
            sessionBar(4, 100, 110, 90, 100));
    for (Direction d : Direction.values()) {
      var tick = new BigDecimal("0.5");
      var buffer = new BigDecimal("0.11");
      assertThat(StopRules.swingStop(d, bars.subList(0, 4), 2, buffer, tick)).isNull();
      assertThat(StopRules.swingStop(d, bars, 2, buffer, tick))
          .isEqualByComparingTo(d == Direction.LONG ? "87.5" : "112.5");
    }
  }

  @Test
  void ambiguousStopResponseDoesNotRecordATighteningOrCancelProtection() {
    var trade = save(2);
    plans.save(managedOn(Timeframe.M5, trade.id(), ManagementStage.BREAK_EVEN, "96096", 2));
    price("97900");
    swingBars();
    when(exchange.editStopPrice(any(), anyLong(), any()))
        .thenThrow(new IllegalStateException("timeout"));
    manager.manageAll();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(STOP_ORDER), atPrice("97260"));
    verify(exchange, never()).cancelOrder(any(), anyLong());
    assertThat(plans.rows.get(trade.id()).stopNow()).isEqualByComparingTo("96096");
  }

  @Test
  void confirmedSwingBeforeTargetOneLeavesInitialStopAlone() {
    var trade = save(4);
    price("96900");
    swingBars();
    manager.manageAll();
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());
    assertThat(plans.rows.get(trade.id()).stage()).isEqualTo(ManagementStage.INITIAL);
  }
}
