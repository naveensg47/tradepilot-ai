package ai.tradepilot.execution.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.RealMarketExitSettings;
import ai.tradepilot.execution.autopilot.RealMarketFrame;
import ai.tradepilot.execution.autopilot.TradingCosts;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The trade manager on a testnet trade judged on the real market (ADR-0113), and the fixes from the
 * 2026-12-21 trades: a long BTC trade of 4 contracts entered at 96,000 on the testnet (the real
 * market was at 95,960, so the shift is +40), stop 95,000, target 1 at 97,000, final target 99,000.
 */
class TradeManagerRealMarketTest {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Instant OPENED = Instant.parse("2026-12-21T03:10:00Z");
  static final long STOP_ORDER = 888;

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private final InMemoryTradeManagementRepository plans = new InMemoryTradeManagementRepository();
  private final LivePriceBook testnet = new LivePriceBook();
  private final Map<String, BigDecimal> real = new HashMap<>();
  private final TradeManagerTest.MutableClock clock =
      new TradeManagerTest.MutableClock(OPENED.plusSeconds(60));
  private RealMarketFrame frame;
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
    frame =
        new RealMarketFrame(
            symbol -> Optional.ofNullable(real.get(symbol)),
            testnet,
            trades,
            RealMarketExitSettings.defaults());
    TradingCosts costs =
        new TradingCosts(
            new BigDecimal("18"),
            Map.of(
                "BTCUSD",
                new TradingCosts.SymbolCost(new BigDecimal("0.05"), new BigDecimal("10"))));
    manager =
        new TradeManager(
            exchange,
            trades,
            plans,
            new TradeLock(),
            TradeManagerSettings.defaults(),
            clock,
            ExchangeOwner.of(USER),
            frame,
            costs);
  }

  @Test
  void aTestnetDipBelowTheStopDoesNotCloseTheTradeWhileTheRealMarketHolds() {
    ManagedTrade t = save("99000");
    testnet("94990"); // the testnet alone ran through the 95,000 stop
    real("95500"); // the real market is 460 points above the stop (+40 shift: 95,540)

    manager.manageAll();

    verify(exchange, never()).placeOrder(any());
    assertThat(plans.rows.get(t.id()).stage()).isEqualTo(ManagementStage.INITIAL);
  }

  @Test
  void theRealMarketReachingTheStopClosesTheTradeAtMarket() {
    ManagedTrade t = save("99000");
    testnet("95200"); // the testnet has not reached the stop yet
    real("94950"); // 94,950 + 40 = 94,990, past the 95,000 stop

    manager.manageAll();

    verify(exchange)
        .placeOrder(
            argThat((OrderRequest o) ->
                o.type() == OrderType.MARKET && o.reduceOnly() && o.size() == 4));
    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.stage()).isEqualTo(ManagementStage.EXITING);
    assertThat(m.exitReason()).isEqualTo(ExitReason.STOP_LOSS);
    assertThat(trades.events)
        .anyMatch(e ->
            e.type() == TradeEventType.EXIT_SENT
                && e.detail().contains("The real market reached the stop 95000"));
  }

  @Test
  void theRealMarketReachingTheFinalTargetClosesTheTrade() {
    ManagedTrade t = save("97000");
    plans.save(breakEven(t.id()));
    real("96970"); // + 40 = 97,010, past the 97,000 final target

    manager.manageAll();

    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.TAKE_PROFIT);
  }

  @Test
  void withoutAFreshRealPriceTheTestnetPriceStillProtectsTheTrade() {
    ManagedTrade t = save("99000");
    testnet("94990");

    manager.manageAll();

    assertThat(plans.rows.get(t.id()).exitReason()).isEqualTo(ExitReason.STOP_LOSS);
  }

  @Test
  void aMovedStopSitsFurtherOutOnDeltaThanTheStopTheAppWatches() {
    ManagedTrade t = save("99000");
    real("96980"); // + 40 = 97,020: target 1
    when(exchange.placeOrder(any())).thenReturn(filled("tm1-" + t.id(), 2, "97020"));

    manager.manageAll();

    // Break-even: 96,000 + the larger of 0.1% (96) and the round-trip fees with tax (about 113).
    TradeManagement m = plans.rows.get(t.id());
    assertThat(m.stage()).isEqualTo(ManagementStage.BREAK_EVEN);
    assertThat(m.stopNow()).isEqualByComparingTo("96113.5");
    // On Delta it sits 0.15% (about 144) lower as a backstop.
    verify(exchange)
        .editStopPrice(
            eq("BTCUSD"),
            eq(STOP_ORDER),
            argThat((BigDecimal p) -> p.compareTo(new BigDecimal("95969")) == 0));
  }

  @Test
  void target1AtTheFinalTargetSkipsThePartialExit() {
    ManagedTrade t = save("97000"); // target 1 = final target, like trade 49 on 2026-12-21
    testnet("97005");
    TradeManager onTestnetPrices =
        new TradeManager(
            exchange,
            trades,
            plans,
            testnet,
            new TradeLock(),
            TradeManagerSettings.defaults(),
            clock,
            ExchangeOwner.of(USER));

    onTestnetPrices.manageAll();

    verify(exchange, never()).placeOrder(any());
    assertThat(plans.rows.get(t.id()).target1Reached()).isTrue();
    assertThat(trades.events).anyMatch(e -> e.detail().contains("is also the final target"));
  }

  /** Saves an open testnet trade with the given final target and a +40 shift. */
  private ManagedTrade save(String finalTarget) {
    ManagedTrade t =
        trades
            .insert(
                new ManagedTrade(
                    null,
                    1,
                    9,
                    USER,
                    "BTCUSD",
                    Direction.LONG,
                    TradeStatus.WAITING_FOR_ENTRY,
                    "tp-1",
                    null,
                    4,
                    0,
                    new BigDecimal("0.001"),
                    new BigDecimal("96000"),
                    new BigDecimal("95000"),
                    new BigDecimal(finalTarget),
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
    frame.record(open.id(), new BigDecimal("40"));
    return open;
  }

  /** The trade after target 1, stop at break-even. */
  private static TradeManagement breakEven(long id) {
    return new TradeManagement(
        id,
        Timeframe.H1,
        new BigDecimal("97000"),
        null,
        new BigDecimal("400"),
        ExitPlan.STANDARD,
        ManagementStage.BREAK_EVEN,
        new BigDecimal("96096"),
        4,
        new BigDecimal("96500"),
        0,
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

  private void testnet(String mark) {
    testnet.onTicker(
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

  private void real(String price) {
    real.put("BTCUSD", new BigDecimal(price));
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
    return new ExchangeOrder(
        STOP_ORDER,
        null,
        "BTCUSD",
        OrderSide.SELL,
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
}
