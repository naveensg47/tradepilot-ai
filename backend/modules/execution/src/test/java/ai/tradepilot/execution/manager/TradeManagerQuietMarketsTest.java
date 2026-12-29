package ai.tradepilot.execution.manager;

import static org.assertj.core.api.Assertions.assertThat;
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
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.RealMarketFrame;
import ai.tradepilot.execution.autopilot.TradingCosts;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.TradeHorizon;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.pipeline.WeekendPrep;
import ai.tradepilot.signal.pipeline.WeekendPrepSettings;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The weekend gap prep (ADR-0120) and scalp to swing (ADR-0121) in the trade manager: a gold scalp
 * of 8 contracts bought at 4,000 with its stop at 3,990, targets 4,010 / 4,020 / 4,030 and a 5
 * minute ATR of 4.
 */
class TradeManagerQuietMarketsTest {

  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant OPENED = Instant.parse("2026-12-18T20:00:00Z");
  private static final Instant CLOSE = Instant.parse("2026-12-18T22:00:00Z");
  private static final long STOP_ORDER = 888;
  private static final long TARGET_ORDER = 999;

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private final InMemoryTradeManagementRepository plans = new InMemoryTradeManagementRepository();
  private final LivePriceBook prices = new LivePriceBook();
  private final TradeManagerTest.MutableClock clock =
      new TradeManagerTest.MutableClock(OPENED.plusSeconds(60));
  private final WeekendPrep weekend = mock(WeekendPrep.class);
  private final SwingRunnerCheck runners = mock(SwingRunnerCheck.class);
  private TradeManager manager;

  @BeforeEach
  void setUp() {
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.getInstrument("XAUTUSD"))
        .thenReturn(
            new Instrument(
                30,
                "XAUTUSD",
                "perpetual_futures",
                new BigDecimal("0.1"),
                new BigDecimal("0.001"),
                true));
    when(exchange.getOpenOrders())
        .thenReturn(
            List.of(
                order(STOP_ORDER, StopKind.STOP_LOSS), order(TARGET_ORDER, StopKind.TAKE_PROFIT)));
    when(weekend.settings()).thenReturn(WeekendPrepSettings.defaults());
    when(weekend.preparing(any(), any())).thenReturn(Optional.empty());
    when(runners.check(any(), any(), any())).thenReturn(Optional.empty());
    manager =
        new TradeManager(
            exchange,
            trades,
            plans,
            new TradeLock(),
            TradeManagerSettings.defaults(),
            clock,
            ExchangeOwner.of(USER),
            RealMarketFrame.exchangeOnly(prices, trades),
            new TradingCosts(
                BigDecimal.ZERO,
                Map.of(
                    "XAUTUSD",
                    new TradingCosts.SymbolCost(new BigDecimal("0.02"), BigDecimal.ZERO))),
            weekend,
            runners);
  }

  @Test
  void aLosingTradeIsClosedBeforeTheWeekend() {
    ManagedTrade t = open(ManagementStage.INITIAL, "3990", 0);
    lastHour();
    price("3997");

    manager.manageAll();

    verify(exchange).placeOrder(argThat(o -> o.reduceOnly() && o.size() == 8));
    assertThat(plan(t).exitReason()).isEqualTo(ExitReason.WEEKEND_CLOSE);
  }

  @Test
  void aFlatTradeIsClosedBeforeTheWeekend() {
    ManagedTrade t = open(ManagementStage.INITIAL, "3990", 0);
    lastHour();
    price("4002.4"); // below a quarter of the 10 points first risked

    manager.manageAll();

    assertThat(plan(t).exitReason()).isEqualTo(ExitReason.WEEKEND_CLOSE);
    assertThat(trades.events).anyMatch(e -> e.detail().contains("this trade is flat"));
  }

  @Test
  void aMultiDayTradeIsHeldOverTheWeekendAndLeftToItsStopAndTarget() {
    ManagedTrade t = open(ManagementStage.INITIAL, "3990", 0);
    plans.rows.clear();
    plans.seeds.put(
        t.decisionId(),
        new PlanSeed(
            Timeframe.H1,
            new BigDecimal("4005"),
            null,
            null,
            null,
            new BigDecimal("4000"),
            new BigDecimal("4005"),
            ExitPlan.MULTI_DAY));
    lastHour();
    manager.onSignalCreated(shortSignal(TradingStyle.SWING));
    price("3997");
    manager.manageAll();
    price("4008"); // past target 1: no partial exit and no new stop either
    manager.manageAll();

    assertThat(plan(t).plan()).isEqualTo(ExitPlan.MULTI_DAY);
    assertThat(plan(t).timeStopAt()).isNull();
    verify(exchange, never()).placeOrder(any());
    verify(exchange, never()).editStopPrice(any(), anyLong(), any());
  }

  @Test
  void aWinnerStaysOpenWithHalfItsProfitKeptOnce() {
    ManagedTrade t = open(ManagementStage.INITIAL, "3990", 0);
    lastHour();
    price("4008");

    manager.manageAll();
    price("4009"); // a little higher: the stop is not moved again and again
    manager.manageAll();

    verify(exchange, never()).placeOrder(any());
    verify(exchange, times(1)).editStopPrice(any(), anyLong(), any());
    verify(exchange).editStopPrice(eq("XAUTUSD"), eq(STOP_ORDER), at("4004"));
    assertThat(plan(t).stage()).isEqualTo(ManagementStage.TRAILING);
  }

  @Test
  void aStopAlreadyTighterIsLeftAlone() {
    ManagedTrade t = open(ManagementStage.TRAILING, "4007", 0);
    lastHour();
    price("4009");

    manager.manageAll();

    verify(exchange, never()).editStopPrice(any(), anyLong(), any());
    verify(exchange, never()).placeOrder(any());
    assertThat(plan(t).stopNow()).isEqualByComparingTo("4007");
  }

  @Test
  void outsideTheLastHourNoTradeIsClosedBecauseOfTheClock() {
    ManagedTrade t = open(ManagementStage.INITIAL, "3990", 0);
    price("3997");

    manager.manageAll();

    verify(exchange, never()).placeOrder(any());
    assertThat(plan(t).stage()).isEqualTo(ManagementStage.INITIAL);
  }

  @Test
  void atTarget2TheLastPartOfAStrongScalpRunsOnAsASwing() {
    ManagedTrade t = open(ManagementStage.BREAK_EVEN, "4001.6", 4);
    chartsAgree();
    price("4020");
    when(exchange.placeOrder(any())).thenReturn(filled(2));

    manager.manageAll();

    TradeManagement m = plan(t);
    assertThat(m.runner()).isTrue();
    assertThat(m.openContracts()).as("half of what was left is still banked").isEqualTo(2);
    assertThat(m.timeframe()).isEqualTo(Timeframe.H1);
    assertThat(m.stopNow()).as("not pulled up to target 1").isEqualByComparingTo("4001.6");
    assertThat(m.runnerTarget()).isEqualByComparingTo("4110");
    verify(exchange).editStopPrice(eq("XAUTUSD"), eq(TARGET_ORDER), at("4110"));
    assertThat(trades.events).anyMatch(e -> e.type() == TradeEventType.SWING_RUNNER);

    // The next pass leaves it alone, also past the scalp's old final target.
    price("4031");
    manager.manageAll();
    assertThat(plan(t).stage()).isEqualTo(ManagementStage.SECURED);
    verify(exchange, times(1)).editStopPrice(any(), anyLong(), any());
  }

  @Test
  void withoutAgreementTheScalpLocksItsProfitAsBefore() {
    ManagedTrade t = open(ManagementStage.BREAK_EVEN, "4001.6", 4);
    price("4020");
    when(exchange.placeOrder(any())).thenReturn(filled(2));

    manager.manageAll();

    assertThat(plan(t).runner()).isFalse();
    // The tighter of target 1 (4,010) and one ATR (4) behind 4,020.
    assertThat(plan(t).stopNow()).isEqualByComparingTo("4016");
  }

  @Test
  void whenDeltaRefusesToMoveTheTakeProfitItStaysAScalp() {
    ManagedTrade t = open(ManagementStage.BREAK_EVEN, "4001.6", 4);
    chartsAgree();
    price("4020");
    when(exchange.placeOrder(any())).thenReturn(filled(2));
    when(exchange.editStopPrice(any(), eq(TARGET_ORDER), any()))
        .thenThrow(new ExchangeRejectedException("no", "invalid_stop_price"));

    manager.manageAll();

    assertThat(plan(t).runner()).isFalse();
    assertThat(plan(t).stopNow()).isEqualByComparingTo("4016");
  }

  @Test
  void aTradeThatBankedNothingNeverRunsOn() {
    ManagedTrade t = open(ManagementStage.BREAK_EVEN, "4001.6", 7); // one contract, below
    plans.save(withContracts(plan(t), 1, 0));
    chartsAgree();
    price("4020");

    manager.manageAll();

    assertThat(plan(t).runner()).isFalse();
    verify(runners, never()).check(any(), any(), any());
  }

  @Test
  void aSwingTrailsOnTheHourlyChartWithTheWideDistance() {
    ManagedTrade t = running();
    clock.set(OPENED.plus(Duration.ofHours(2)));
    price("4060");

    // A 5 minute close moves nothing; the hourly close does: 2 x 15 behind the best price.
    candle(Timeframe.M5, OPENED.plus(Duration.ofMinutes(110)), "4061", "4055");
    manager.manageAll();
    verify(exchange, never()).editStopPrice(any(), eq(STOP_ORDER), any());

    candle(Timeframe.H1, OPENED.plus(Duration.ofHours(1)), "4062", "4030");
    manager.manageAll();
    assertThat(plan(t).stopNow()).isEqualByComparingTo("4032");
    assertThat(plan(t).stage()).isEqualTo(ManagementStage.SECURED);
  }

  @Test
  void aScalpTheOtherWayDoesNotEndASwingButABiggerTradeDoes() {
    ManagedTrade t = running();
    price("4040");

    manager.onSignalCreated(shortSignal(TradingStyle.SCALP));
    manager.manageAll();
    assertThat(plan(t).stage()).isEqualTo(ManagementStage.SECURED);

    manager.onSignalCreated(shortSignal(TradingStyle.INTRADAY));
    when(exchange.placeOrder(any())).thenReturn(filled(2));
    manager.manageAll();
    assertThat(plan(t).exitReason()).isEqualTo(ExitReason.EARLY_EXIT);
  }

  /** The last hour before gold's Friday close. */
  private void lastHour() {
    clock.set(CLOSE.minus(Duration.ofMinutes(30)));
    when(weekend.preparing(eq("XAUTUSD"), any()))
        .thenReturn(Optional.of(new WeekendPrep.Weekend(CLOSE, CLOSE.plus(Duration.ofHours(49)))));
  }

  /** The 1 hour and 4 hour charts agree; an hourly ATR of 15 and a target 90 points on. */
  private void chartsAgree() {
    when(runners.check(eq("XAUTUSD"), eq(Direction.LONG), any()))
        .thenReturn(
            Optional.of(
                new SwingRunnerCheck.Runner(
                    new BigDecimal("15"), new BigDecimal("90"), "1h up, 4h up")));
  }

  /** A trade that already runs on as a swing. */
  private ManagedTrade running() {
    ManagedTrade t = open(ManagementStage.BREAK_EVEN, "4001.6", 6);
    plans.save(
        plan(t)
            .withTarget2Hit(OPENED)
            .asRunner(Timeframe.H1, new BigDecimal("15"), new BigDecimal("4110"), OPENED));
    return t;
  }

  /** Saves an open trade and where the manager has it. */
  private ManagedTrade open(ManagementStage stage, String stop, long banked) {
    ManagedTrade t =
        trades
            .insert(
                new ManagedTrade(
                    null,
                    1,
                    9,
                    USER,
                    "XAUTUSD",
                    Direction.LONG,
                    TradeStatus.WAITING_FOR_ENTRY,
                    "tp-1",
                    null,
                    8,
                    0,
                    new BigDecimal("0.001"),
                    new BigDecimal("4000"),
                    new BigDecimal("3990"),
                    new BigDecimal("4030"),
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
    ManagedTrade open = t.opened(8, new BigDecimal("4000"), OPENED);
    trades.update(open);
    plans.save(
        new TradeManagement(
            open.id(),
            Timeframe.M5,
            new BigDecimal("4010"),
            new BigDecimal("4020"),
            new BigDecimal("4"),
            ExitPlan.STANDARD,
            stage,
            new BigDecimal(stop),
            8 - banked,
            new BigDecimal("4000"),
            banked,
            stage == ManagementStage.INITIAL ? null : OPENED,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            OPENED));
    return open;
  }

  /** The same state with other contract counts. */
  private static TradeManagement withContracts(TradeManagement m, long open, long banked) {
    return new TradeManagement(
        m.tradeId(),
        m.timeframe(),
        m.target1(),
        m.target2(),
        m.atr(),
        m.plan(),
        m.stage(),
        m.stopNow(),
        open,
        m.bestPrice(),
        banked,
        m.target1HitAt(),
        null,
        null,
        null,
        null,
        null,
        null,
        0,
        OPENED);
  }

  private TradeManagement plan(ManagedTrade t) {
    return plans.rows.get(t.id());
  }

  private void price(String mark) {
    prices.onTicker(
        new TickerUpdatedEvent(
            new Ticker(
                "XAUTUSD",
                new BigDecimal(mark),
                new BigDecimal(mark),
                null,
                null,
                null,
                clock.instant())));
  }

  private void candle(Timeframe tf, Instant open, String high, String low) {
    manager.onCandleClosed(
        new CandleClosedEvent(
            new Candle(
                "XAUTUSD",
                tf,
                open,
                new BigDecimal(low),
                new BigDecimal(high),
                new BigDecimal(low),
                new BigDecimal(high),
                BigDecimal.ONE),
            open));
  }

  /** A stored decision to sell, of the given type. */
  private SignalCreatedEvent shortSignal(TradingStyle style) {
    TradeSignal signal = mock(TradeSignal.class);
    when(signal.direction()).thenReturn(Direction.SHORT);
    when(signal.horizon()).thenReturn(new TradeHorizon(style, Timeframe.M15, BigDecimal.TEN));
    Decision decision = mock(Decision.class);
    when(decision.signal()).thenReturn(signal);
    when(decision.symbol()).thenReturn("XAUTUSD");
    when(decision.decidedAt()).thenReturn(clock.instant());
    return new SignalCreatedEvent(decision);
  }

  private static BigDecimal at(String price) {
    return argThat((BigDecimal p) -> p != null && p.compareTo(new BigDecimal(price)) == 0);
  }

  /** An untriggered stop or take-profit order on gold. */
  private static ExchangeOrder order(long id, StopKind kind) {
    return exchangeOrder(id, 8, 8, OrderState.PENDING, null, kind);
  }

  /** A filled market exit. */
  private static ExchangeOrder filled(long size) {
    return exchangeOrder(950, size, 0, OrderState.FILLED, new BigDecimal("4020"), null);
  }

  private static ExchangeOrder exchangeOrder(
      long id, long size, long unfilled, OrderState state, BigDecimal fill, StopKind kind) {
    return new ExchangeOrder(
        id,
        null,
        "XAUTUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        size,
        unfilled,
        null,
        state,
        OPENED,
        fill,
        BigDecimal.ZERO,
        true,
        kind);
  }
}
