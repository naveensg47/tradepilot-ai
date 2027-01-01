package ai.tradepilot.execution.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.RealMarketExitSettings;
import ai.tradepilot.execution.autopilot.RealMarketFrame;
import ai.tradepilot.execution.autopilot.TradingCosts;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEvent;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Putting a missing stop back (ADR-0155), against a small stand-in for the exchange's order book: a
 * trade of 4 BTC contracts entered at 96,000 with its stop at 95,000 and the price at 96,200.
 */
class StopRestorerTest {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Instant OPENED = Instant.parse("2026-12-28T03:10:00Z");

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private final InMemoryTradeManagementRepository plans = new InMemoryTradeManagementRepository();
  private final TradeManagerTest.MutableClock clock =
      new TradeManagerTest.MutableClock(OPENED.plusSeconds(60));

  /** Every order the exchange knows, by id, and the position it holds. */
  private final Map<Long, ExchangeOrder> orders = new HashMap<>();

  private final List<Position> positions = new ArrayList<>();
  private RealMarketFrame frame;
  private StopRestorer restorer;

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
    when(exchange.getOpenOrders()).thenAnswer(i -> openOrders());
    when(exchange.getPositions()).thenAnswer(i -> List.copyOf(positions));
    when(exchange.findOrder(anyString()))
        .thenAnswer(i ->
            orders.values().stream()
                .filter(o -> i.getArgument(0).equals(o.clientOrderId()))
                .findFirst());
    when(exchange.placeStopLoss(any(), any(), anyLong(), any(), any()))
        .thenAnswer(i ->
            put(stop(900 + orders.size(), i.getArgument(4), i.getArgument(1), i.getArgument(2))));
    when(exchange.editStopPrice(any(), anyLong(), any()))
        .thenAnswer(i -> orders.get(i.<Long>getArgument(1)));
    when(exchange.cancelOrder(any(), anyLong()))
        .thenAnswer(i -> put(cancelled(orders.get(i.<Long>getArgument(1)))));
    price("96200");
    LivePriceBook prices = new LivePriceBook();
    frame =
        new RealMarketFrame(
            symbol -> Optional.empty(), prices, trades, RealMarketExitSettings.defaults());
    TradeManager manager =
        new TradeManager(
            exchange,
            trades,
            plans,
            new TradeLock(),
            TradeManagerSettings.defaults(),
            clock,
            ExchangeOwner.of(USER),
            frame,
            TradingCosts.none());
    restorer = new StopRestorer(exchange, trades, plans, frame, manager, clock);
  }

  @Test
  void aBuyStopCannotProtectALongPosition() {
    open(Direction.LONG);
    put(stop(888, null, OrderSide.BUY, 4));

    pass();
    pass();
    pass();

    verify(exchange, times(1))
        .placeStopLoss(eq("BTCUSD"), eq(OrderSide.SELL), eq(4L), at("95000"), any());
    verify(exchange, never()).cancelOrder("BTCUSD", 888);
  }

  @Test
  void aStopMissingTwiceInARowIsPutBackOnce() {
    ManagedTrade t = open(Direction.LONG);

    assertThat(pass()).isEmpty();
    verify(exchange, never()).placeStopLoss(any(), any(), anyLong(), any(), any());

    assertThat(pass()).singleElement().matches(ExchangeOrder::isStopLoss);
    pass();
    pass();

    verify(exchange, times(1))
        .placeStopLoss(
            eq("BTCUSD"), eq(OrderSide.SELL), eq(4L), at("95000"), eq("tps-" + t.id() + "-1"));
    assertThat(restored())
        .singleElement()
        .satisfies(e ->
            assertThat(e.detail())
                .isEqualTo(
                    "The stop-loss was missing on Delta. The app put it back at 95000 for 4 contracts."));
    assertThat(restorer.trouble(t.id())).isEmpty();
  }

  @Test
  void aStopThatIsThereIsLeftAlone() {
    open(Direction.LONG);
    put(stop(888, null, OrderSide.SELL, 4));

    List<ExchangeOrder> book = openOrders();
    restorer.keep(USER, trades.findLive(), positions, book);
    restorer.keep(USER, trades.findLive(), positions, book);

    verifyNoInteractions(exchange); // The usual pass costs no extra call to Delta.
  }

  @Test
  void aStopMissingOnlyOnceIsNotReplaced() {
    open(Direction.LONG);
    pass();
    put(stop(888, null, OrderSide.SELL, 4));
    pass();
    orders.clear();
    pass(); // The count starts again.

    verify(exchange, never()).placeStopLoss(any(), any(), anyLong(), any(), any());
  }

  @Test
  void aMovedStopGoesBackWhereItWasMovedTo() {
    ManagedTrade t = open(Direction.LONG);
    plans.save(plan(t.id(), ManagementStage.BREAK_EVEN, "96100", 2, null));
    positions.set(0, new Position("BTCUSD", 2, null));

    pass();
    pass();

    verify(exchange).placeStopLoss(any(), any(), eq(2L), at("96100"), any());
  }

  @Test
  void aTestnetTradeGetsItsStopALittleFurtherOut() {
    ManagedTrade t = open(Direction.LONG);
    frame.record(t.id(), new BigDecimal("40"));

    pass();
    pass();

    // 0.15% under 95,000, as with the entry (ADR-0113).
    verify(exchange).placeStopLoss(any(), any(), eq(4L), at("94857.5"), any());
    assertThat(restored().getFirst().detail())
        .contains("at 95000 for 4 contracts (on Delta a little further out, at 94857.5)");
  }

  @Test
  void aShortIsClosedByABuyStop() {
    open(Direction.SHORT);

    pass();
    pass();

    verify(exchange).placeStopLoss(any(), eq(OrderSide.BUY), eq(4L), at("97000"), any());
  }

  @Test
  void aStopThatJustFiredIsNotReplaced() {
    open(Direction.LONG);
    pass();
    List<Position> before = List.copyOf(positions);
    positions.clear(); // Flat by the time of the last look.

    restorer.keep(USER, trades.findLive(), before, List.of());

    verify(exchange, never()).placeStopLoss(any(), any(), anyLong(), any(), any());
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void aPricePastTheStopClosesTheTradeAtMarket() {
    ManagedTrade t = open(Direction.LONG);
    price("94990");
    pass();
    pass();
    pass(); // The close is on its way: nothing more is sent.

    verify(exchange, never()).placeStopLoss(any(), any(), anyLong(), any(), any());
    verify(exchange, times(1))
        .placeOrder(
            argThat((OrderRequest o) ->
                o.type() == OrderType.MARKET && o.reduceOnly() && o.size() == 4));
    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.STOP_LOSS);
    assertThat(trades.events(t.id()))
        .anyMatch(e ->
            e.type() == TradeEventType.EXIT_SENT
                && e.detail().contains("the price (94990) is already past it (95000)"));
  }

  @Test
  void aRefusedStopIsSaidAndTriedAgain() {
    ManagedTrade t = open(Direction.LONG);
    doThrow(new ExchangeRejectedException("no", "insufficient_margin"))
        .doAnswer(i -> put(stop(901, i.getArgument(4), i.getArgument(1), i.getArgument(2))))
        .when(exchange)
        .placeStopLoss(any(), any(), anyLong(), any(), any());
    pass();

    assertThat(pass()).isEmpty();
    assertThat(restorer.trouble(t.id()))
        .contains("Delta refused to take it back (insufficient_margin)", "only while it runs");
    assertThat(restored()).isEmpty();

    assertThat(pass()).hasSize(1);
    assertThat(restorer.trouble(t.id())).isEmpty();
    assertThat(restored()).hasSize(1);
  }

  @Test
  void aLostAnswerIsFoundAndNeverSentTwice() {
    ManagedTrade t = open(Direction.LONG);
    doAnswer(
            i -> {
              put(stop(901, i.getArgument(4), i.getArgument(1), i.getArgument(2)));
              throw new ExchangeException("timeout", "io_error", true, null);
            })
        .when(exchange)
        .placeStopLoss(any(), any(), anyLong(), any(), any());
    pass();
    pass();
    assertThat(restorer.trouble(t.id())).contains("Delta did not answer");

    pass();
    pass();

    verify(exchange, times(1)).placeStopLoss(any(), any(), anyLong(), any(), any());
    assertThat(restored()).hasSize(1);
    assertThat(restorer.trouble(t.id())).isEmpty();
  }

  @Test
  void anOrderThatNeverArrivedIsSentAgainUnderTheSameId() {
    ManagedTrade t = open(Direction.LONG);
    doThrow(new ExchangeException("timeout", "io_error", true, null))
        .doAnswer(i -> put(stop(901, i.getArgument(4), i.getArgument(1), i.getArgument(2))))
        .when(exchange)
        .placeStopLoss(any(), any(), anyLong(), any(), any());
    pass();
    pass();
    pass();

    // The same id, so Delta would refuse it if the first one did arrive late.
    verify(exchange, times(2))
        .placeStopLoss(any(), any(), anyLong(), any(), eq("tps-" + t.id() + "-1"));
    assertThat(restored()).hasSize(1);
  }

  @Test
  void aStopLostASecondTimeGetsANewId() {
    ManagedTrade t = open(Direction.LONG);
    pass();
    pass();
    orders.replaceAll((id, o) -> cancelled(o));
    pass();
    pass();

    verify(exchange).placeStopLoss(any(), any(), anyLong(), any(), eq("tps-" + t.id() + "-2"));
    assertThat(openOrders()).hasSize(1);
  }

  @Test
  void rejectedCleanupKeepsTheOrphanVisibleToReconciliation() {
    ManagedTrade t = open(Direction.LONG);
    pass();
    pass();
    trades.update(t.withStatus(TradeStatus.CLOSED, null, clock.instant()));
    positions.clear();
    doThrow(new ExchangeRejectedException("cancel refused", "forbidden"))
        .when(exchange)
        .cancelOrder(any(), anyLong());
    assertThat(pass()).hasSize(1).containsExactlyElementsOf(openOrders());
  }

  @Test
  void pendingCancellationKeepsTheOrphanVisibleToReconciliation() {
    ManagedTrade t = open(Direction.LONG);
    pass();
    pass();
    trades.update(t.withStatus(TradeStatus.CLOSED, null, clock.instant()));
    positions.clear();
    doAnswer(i -> orders.get(i.<Long>getArgument(1))).when(exchange).cancelOrder(any(), anyLong());
    assertThat(pass()).hasSize(1).containsExactlyElementsOf(openOrders());
  }

  @Test
  void aStopLeftBehindByAClosedTradeIsCancelled() {
    ManagedTrade t = open(Direction.LONG);
    pass();
    pass();
    trades.update(t.withStatus(TradeStatus.CLOSED, null, clock.instant()));
    positions.clear();

    assertThat(pass()).isEmpty();
    assertThat(openOrders()).isEmpty();
  }

  @Test
  void afterAPartialExitTheStopIsReplacedForWhatIsLeft() {
    ManagedTrade t = open(Direction.LONG);
    pass();
    pass();
    plans.save(plan(t.id(), ManagementStage.BREAK_EVEN, "96100", 2, null));
    positions.set(0, new Position("BTCUSD", 2, null));

    assertThat(pass()).singleElement().matches(o -> o.size() == 2);

    assertThat(openOrders()).hasSize(1);
    verify(exchange).placeStopLoss(any(), any(), eq(2L), at("96100"), any());
    assertThat(restored()).as("told once, not again for a new size").hasSize(1);
  }

  @Test
  void undersizedReturningStopCannotDisplaceFullProtection() {
    open(Direction.LONG);
    pass();
    pass();
    put(stop(888, null, OrderSide.SELL, 1));
    pass();
    assertThat(openOrders()).anyMatch(o -> o.size() == 4);
    verify(exchange, never()).cancelOrder(any(), anyLong());
  }

  @Test
  void aBareEditReplyStillEndsTheHandover() {
    handoverEndsAfterAReplyOfSize(0);
  }

  @Test
  void anEditReplyWithoutAnUnfilledSizeStillEndsTheHandover() {
    handoverEndsAfterAReplyOfSize(4);
  }

  /** The first stop comes back and Delta's answer to the edit gives no unfilled size. */
  private void handoverEndsAfterAReplyOfSize(long size) {
    open(Direction.LONG);
    pass();
    pass();
    put(stop(888, null, OrderSide.SELL, 4));
    when(exchange.editStopPrice(any(), anyLong(), any()))
        .thenAnswer(i ->
            ExchangeOrder.basic(
                i.getArgument(1), null, null, null, null, size, 0, null, OrderState.PENDING, null));

    pass();
    pass();

    assertThat(openOrders()).extracting(ExchangeOrder::exchangeOrderId).containsExactly(888L);
    verify(exchange).editStopPrice(any(), anyLong(), any());
  }

  @Test
  void returningSplitStopsBothFollowBeforeBackupIsRemoved() {
    open(Direction.LONG);
    pass();
    pass();
    put(stop(888, null, OrderSide.SELL, 2));
    put(stop(889, null, OrderSide.SELL, 2));
    pass();
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(888L), at("95000"));
    verify(exchange).editStopPrice(eq("BTCUSD"), eq(889L), at("95000"));
    assertThat(openOrders()).hasSize(2);
  }

  @Test
  void smallerEditedStopCannotDisplaceFullProtection() {
    open(Direction.LONG);
    pass();
    pass();
    put(stop(888, null, OrderSide.SELL, 4));
    doAnswer(i -> put(stop(888, null, OrderSide.SELL, 1)))
        .when(exchange)
        .editStopPrice(any(), eq(888L), any());
    List<ExchangeOrder> snapshot = pass();
    assertThat(openOrders()).anyMatch(o -> o.size() == 4);
    assertThat(snapshot).anyMatch(o -> o.exchangeOrderId() == 888 && o.size() == 1);
    verify(exchange, never()).cancelOrder(any(), anyLong());
  }

  @Test
  void whenTheFirstStopShowsUpAgainOnlyItStays() {
    open(Direction.LONG);
    pass();
    pass();
    put(stop(888, null, OrderSide.SELL, 4));

    assertThat(pass()).singleElement().matches(o -> o.exchangeOrderId() == 888);

    verify(exchange).editStopPrice(eq("BTCUSD"), eq(888L), at("95000"));
    assertThat(openOrders()).hasSize(1);
  }

  @Test
  void aTradeBeingClosedOrWithAnotherSizeIsLeftAlone() {
    ManagedTrade t = open(Direction.LONG);
    plans.save(plan(t.id(), ManagementStage.EXITING, "95000", 4, "tmx-" + t.id()));
    pass();
    pass();
    plans.save(plan(t.id(), ManagementStage.INITIAL, "95000", 4, null));
    positions.set(0, new Position("BTCUSD", 3, null));
    pass();
    pass();
    positions.set(0, new Position("BTCUSD", -4, null));
    pass();
    pass();

    verify(exchange, never()).placeStopLoss(any(), any(), anyLong(), any(), any());
  }

  @Test
  void anotherAccountsTradeIsLeftAlone() {
    open(Direction.LONG);

    restorer.keep(UUID.randomUUID(), trades.findLive(), positions, List.of());
    restorer.keep(null, trades.findLive(), positions, List.of());
    restorer.keep(UUID.randomUUID(), trades.findLive(), positions, List.of());

    verify(exchange, never()).placeStopLoss(any(), any(), anyLong(), any(), any());
  }

  @Test
  void aPutBackStopIsNotAPartialExit() {
    assertThat(TradeManager.tradeOf("tps-41-2")).contains(41L);
    assertThat(TradeManager.isPartialExit("tps-41-2")).isFalse();
    assertThat(TradeManager.isPartialExit("tm2-41")).isTrue();
  }

  /** One reconciliation pass's call. */
  private List<ExchangeOrder> pass() {
    return restorer.keep(USER, trades.findLive(), List.copyOf(positions), openOrders());
  }

  private List<ExchangeOrder> openOrders() {
    return orders.values().stream().filter(o -> o.state() == OrderState.PENDING).toList();
  }

  private List<TradeEvent> restored() {
    return trades.events.stream().filter(e -> e.type() == TradeEventType.STOP_RESTORED).toList();
  }

  private ExchangeOrder put(ExchangeOrder o) {
    orders.put(o.exchangeOrderId(), o);
    return o;
  }

  private void price(String mark) {
    when(exchange.getTicker("BTCUSD"))
        .thenReturn(
            new Ticker("BTCUSD", BigDecimal.ONE, new BigDecimal(mark), null, null, null, OPENED));
  }

  /** Matches a price by value. */
  private static BigDecimal at(String price) {
    return argThat((BigDecimal p) -> p != null && p.compareTo(new BigDecimal(price)) == 0);
  }

  /** Saves an open trade of 4 contracts, stop 1,000 points away, and its position. */
  private ManagedTrade open(Direction direction) {
    boolean isLong = direction == Direction.LONG;
    ManagedTrade t =
        trades
            .insert(
                new ManagedTrade(
                    null,
                    1,
                    9,
                    USER,
                    "BTCUSD",
                    direction,
                    TradeStatus.WAITING_FOR_ENTRY,
                    "tp-1",
                    null,
                    4,
                    0,
                    new BigDecimal("0.001"),
                    new BigDecimal("96000"),
                    new BigDecimal(isLong ? "95000" : "97000"),
                    new BigDecimal(isLong ? "99000" : "93000"),
                    null,
                    null,
                    null,
                    null,
                    new BigDecimal("1.5"),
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
    ManagedTrade open = t.opened(4, new BigDecimal("96000"), OPENED);
    trades.update(open);
    positions.add(new Position("BTCUSD", isLong ? 4 : -4, null));
    return open;
  }

  private static TradeManagement plan(
      long id, ManagementStage stage, String stop, long contracts, String pending) {
    return new TradeManagement(
        id,
        Timeframe.H1,
        new BigDecimal("97000"),
        null,
        new BigDecimal("400"),
        ExitPlan.STANDARD,
        stage,
        new BigDecimal(stop),
        contracts,
        new BigDecimal("96500"),
        4 - contracts,
        OPENED,
        null,
        null,
        pending,
        pending == null ? null : PendingKind.EXIT,
        pending == null ? null : OPENED,
        null,
        0,
        OPENED);
  }

  private static ExchangeOrder stop(long id, String clientId, OrderSide side, long size) {
    return new ExchangeOrder(
        id,
        clientId,
        "BTCUSD",
        side,
        OrderType.MARKET,
        size,
        size,
        null,
        OrderState.PENDING,
        OPENED,
        null,
        null,
        true,
        StopKind.STOP_LOSS);
  }

  private static ExchangeOrder cancelled(ExchangeOrder o) {
    return new ExchangeOrder(
        o.exchangeOrderId(),
        o.clientOrderId(),
        o.symbol(),
        o.side(),
        o.type(),
        o.size(),
        o.unfilledSize(),
        null,
        OrderState.CANCELLED,
        o.createdAt(),
        null,
        null,
        true,
        o.stopKind());
  }
}
