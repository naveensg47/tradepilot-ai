package ai.tradepilot.execution.autopilot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Tests sending an allowed signal as a bracket order: sizing, last checks and every answer. */
class BracketOrderPlacerTest {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Instant CANDLE = Instant.parse("2026-12-09T09:00:00Z");
  static final Instant NOW = CANDLE.plus(Duration.ofMinutes(60)).plusSeconds(20);
  static final BigDecimal FIVE = new BigDecimal("5");

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  private final LivePriceBook prices = new LivePriceBook();
  private BracketOrderPlacer placer;
  private final ai.tradepilot.risk.discipline.ExchangeSyncStatus sync =
      mock(ai.tradepilot.risk.discipline.ExchangeSyncStatus.class);

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "BTCUSD,LONG,false", "BTCUSD,SHORT,false", "BTCUSD,LONG,true", "BTCUSD,SHORT,true",
    "XAUTUSD,LONG,false", "XAUTUSD,SHORT,false", "XAUTUSD,LONG,true", "XAUTUSD,SHORT,true"
  })
  void equivalentAiAndAdoptedPlansUseTheSameCostBudget(
      String symbol, Direction side, boolean adopted) {
    boolean btc = symbol.equals("BTCUSD");
    BigDecimal entry = bd(btc ? "96000" : "3000");
    BigDecimal distance = bd(btc ? "1000" : "10");
    BigDecimal step = distance.multiply(BigDecimal.valueOf(side.sign()));
    BigDecimal stop = entry.subtract(step);
    BigDecimal target = entry.add(step.multiply(bd("3")));
    var levels =
        new TradeLevels(
            entry,
            stop,
            entry.add(step),
            entry.add(step.multiply(bd("2"))),
            target,
            distance,
            bd("3"),
            null);
    var signal =
        new TradeSignal(
            side,
            SetupType.TREND_PULLBACK,
            4,
            levels,
            null,
            bd("10000"),
            SignalTracking.created(),
            null);
    if (adopted)
      signal =
          signal.withStrategy(
              new ai.tradepilot.signal.decision.StrategyPlan(5L, "test", BigDecimal.ZERO, 12));
    var decision =
        new Decision(
            9L,
            symbol,
            Timeframe.H1,
            CANDLE,
            NOW,
            entry,
            null,
            null,
            null,
            null,
            DecisionOutcome.SIGNAL,
            null,
            null,
            null,
            null,
            null,
            signal);
    when(exchange.getInstrument(symbol))
        .thenReturn(new Instrument(27, symbol, "perpetual_futures", bd("0.1"), bd("0.001"), true));
    when(exchange.placeOrder(any()))
        .thenAnswer(i -> {
          OrderRequest r = i.getArgument(0);
          return ExchangeOrder.basic(
              777,
              r.clientOrderId(),
              symbol,
              r.side(),
              r.type(),
              r.size(),
              r.size(),
              entry,
              OrderState.OPEN,
              NOW);
        });
    var costs =
        new TradingCosts(
            bd("18"),
            java.util.Map.of(
                "BTCUSD",
                new TradingCosts.SymbolCost(bd("0.05"), bd("10")),
                "XAUTUSD",
                new TradingCosts.SymbolCost(bd("0.01"), bd("0.3"))));
    var trade =
        realMarketPlacer(null, costs).place(decision, 41, USER, bd("0.5"), FIVE).orElseThrow();
    // Synthetic contract multiplier 0.001. 50 USD divided by loss including tax and stop slippage.
    long quantity = btc ? 44 : 4542;
    assertThat(trade.contracts()).isEqualTo(quantity);
    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange).placeOrder(sent.capture());
    var order = sent.getValue();
    assertThat(order.size()).isEqualTo(quantity);
    assertThat(order.side()).isEqualTo(side.entrySide());
    assertThat(trade.stopPrice()).isEqualByComparingTo(stop);
    assertThat(trade.takeProfitPrice()).isEqualByComparingTo(target);
    // ADR-0113 puts both testnet backstops 0.15% farther out, rounded to the tick.
    boolean buy = side == Direction.LONG;
    assertThat(order.stopLossPrice())
        .isEqualByComparingTo(btc ? (buy ? "94857.5" : "97145.5") : (buy ? "2985.5" : "3014.6"));
    assertThat(order.takeProfitPrice())
        .isEqualByComparingTo(btc ? (buy ? "99148.5" : "92860.5") : (buy ? "3034.6" : "2965.5"));
  }

  @Test
  void noPlacementBeforeCleanReconciliation() {
    when(sync.readyForEntry(USER)).thenReturn(false);
    assertThat(placer.place(longSignal(), 41, USER, FIVE, FIVE)).isEmpty();
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).placeOrder(any());
  }

  @BeforeEach
  void setUp() {
    when(sync.readyForEntry(USER)).thenReturn(true);
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.isTestnet()).thenReturn(true);
    when(exchange.getInstrument("BTCUSD"))
        .thenReturn(
            new Instrument(
                27,
                "BTCUSD",
                "perpetual_futures",
                new BigDecimal("0.5"),
                new BigDecimal("0.001"),
                true));
    when(exchange.getBalance("USD")).thenReturn(new BigDecimal("10000"));
    placer =
        new BracketOrderPlacer(
            exchange,
            sync,
            trades,
            new PositionSizer(),
            new WalletEquity(exchange, TradingProperties.defaults(), clock),
            prices,
            TradingProperties.defaults(),
            clock,
            ExchangeOwner.of(USER),
            (u, entry) -> {
              entry.run();
              return true;
            });
  }

  @Test
  void aKilledAccountSendsNothing() {
    BracketOrderPlacer killed =
        new BracketOrderPlacer(
            exchange,
            sync,
            trades,
            new PositionSizer(),
            new WalletEquity(exchange, TradingProperties.defaults(), clock),
            prices,
            TradingProperties.defaults(),
            clock,
            ExchangeOwner.of(USER),
            (u, entry) -> false);
    assertThat(killed.place(longSignal(), 41, USER, FIVE, FIVE)).isEmpty();
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void nonOwnerCannotPlaceOrders() {
    assertThat(placer.place(longSignal(), 41, UUID.randomUUID(), FIVE, FIVE)).isEmpty();
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void sendsALimitEntryWithStopAndTargetSizedFromTheWallet() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange).placeOrder(sent.capture());
    OrderRequest r = sent.getValue();
    // 0.5% of 10,000 = 50 USD; risk per contract = 1,000 x 0.001 = 1 USD -> 50 contracts.
    assertThat(r.size()).isEqualTo(50);
    assertThat(r.side()).isEqualTo(OrderSide.BUY);
    assertThat(r.type()).isEqualTo(OrderType.LIMIT);
    assertThat(r.limitPrice()).isEqualByComparingTo("96000");
    assertThat(r.stopLossPrice()).isEqualByComparingTo("95000");
    assertThat(r.takeProfitPrice()).isEqualByComparingTo("99000");
    assertThat(r.clientOrderId()).isEqualTo("tp-41");
    assertThat(r.reduceOnly()).isFalse();
    verify(exchange).setLeverage("BTCUSD", FIVE);
    assertThat(trade.status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trade.exchangeOrderId()).isEqualTo(777L);
    assertThat(trade.entryExpiresAt()).isEqualTo(CANDLE.plus(Duration.ofHours(2)));
    assertThat(trade.riskAmount()).isEqualByComparingTo("50");
    assertThat(trades.events)
        .extracting(e -> e.type())
        .containsExactly(TradeEventType.SENT, TradeEventType.ACCEPTED);
  }

  /** ADR-0127: a safety mode's cut reaches the order, and the trade's history says so. */
  @Test
  void aSafetyModeSendsFewerContracts() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade =
        placer
            .place(
                longSignal(),
                41,
                USER,
                bd("0.25"),
                bd("0.5"),
                "a safety mode is on",
                FIVE,
                EntryFence.NONE)
            .get();

    assertThat(trade.contracts()).isEqualTo(25);
    assertThat(trade.riskAmount()).isEqualByComparingTo("25");
    assertThat(trades.events.getFirst().detail())
        .contains("25 contracts instead of the usual 50, because a safety mode is on");
  }

  /** ADR-0146: a strategy on trial trades one contract, and its risk is that contract's. */
  @Test
  void theSidewaysTrialSendsOneContract() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade =
        placer.place(longSignal(SetupType.RANGE_TRIAL), 41, USER, bd("0.5"), FIVE).get();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange).placeOrder(sent.capture());
    assertThat(sent.getValue().size()).isEqualTo(1);
    assertThat(trade.contracts()).isEqualTo(1);
    assertThat(trade.riskAmount()).isEqualByComparingTo("1");
    assertThat(trades.events.getFirst().detail()).contains("this strategy is on trial");
  }

  /** ADR-0146: "smallest" never means more than the risk limits allow. */
  @Test
  void theSidewaysTrialIsRefusedWhenOneContractRisksTooMuch() {
    when(exchange.getBalance("USD")).thenReturn(new BigDecimal("100"));

    ManagedTrade trade =
        placer.place(longSignal(SetupType.RANGE_TRIAL), 41, USER, bd("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    verify(exchange, never()).placeOrder(any());
  }

  /** IR-14: a fence that blocks rejects the trade with its reason and sends nothing. */
  @Test
  void theFinalFenceBlocksAStaleApproval() {
    ManagedTrade trade =
        placer
            .place(
                longSignal(),
                41,
                USER,
                new BigDecimal("0.5"),
                FIVE,
                () -> Optional.of("Your limits tightened before the order was sent"))
            .get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("limits tightened");
    verify(exchange, never()).placeOrder(any());
  }

  /** IR-14: a fence that cannot run blocks the order (fail closed). */
  @Test
  void aFenceThatFailsBlocksTheOrder() {
    ManagedTrade trade =
        placer
            .place(
                longSignal(),
                41,
                USER,
                new BigDecimal("0.5"),
                FIVE,
                () -> {
                  throw new IllegalStateException("database down");
                })
            .get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("last safety check");
    verify(exchange, never()).placeOrder(any());
  }

  /** IR-14: a fence that passes lets the order go out as before. */
  @Test
  void aPassingFenceSendsTheOrder() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade =
        placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE, EntryFence.NONE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    verify(exchange, times(1)).placeOrder(any());
  }

  @Test
  void aFilledAnswerOpensTheTradeAtOnce() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.FILLED));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.OPEN);
    assertThat(trade.entryPrice()).isEqualByComparingTo("95990");
    assertThat(trade.filledContracts()).isEqualTo(50);
  }

  @Test
  void theSameCheckIsNeverSentTwice() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE);
    Optional<ManagedTrade> second =
        placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE);

    assertThat(second).isEmpty();
    verify(exchange, times(1)).placeOrder(any());
  }

  @Test
  void aRefusalIsRecordedAndNotRetried() {
    when(exchange.placeOrder(any()))
        .thenThrow(new ExchangeRejectedException("no margin", "insufficient_margin"));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("insufficient_margin");
    verify(exchange, times(1)).placeOrder(any());
  }

  @Test
  void aLostAnswerLeavesTheTradeUnconfirmedForReconciliation() {
    when(exchange.placeOrder(any()))
        .thenThrow(new ExchangeException("timeout", "io_error", true, null));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.UNCONFIRMED);
  }

  @Test
  void priceCrossingTheStopWhileWaitingForTheWalletBlocksPlacement() {
    placer = placerWith(withoutAlignment());
    prices.onTicker(new TickerUpdatedEvent(ticker("96000")));
    when(exchange.getBalance("USD"))
        .thenAnswer(call -> {
          prices.onTicker(new TickerUpdatedEvent(ticker("94900")));
          return new BigDecimal("10000");
        });
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    verify(exchange, never()).placeOrder(any());
    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("already passed the stop");
  }

  @Test
  void skipsWhenThePriceAlreadyPassedTheStop() {
    placer = placerWith(withoutAlignment());
    prices.onTicker(new TickerUpdatedEvent(ticker("94900")));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("already passed the stop");
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void movesARealMarketPlanToTheTestnetPriceKeepingItsDistances() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));
    // analysed close 96,000 on the real market; the testnet trades 10.3 higher
    prices.onTicker(new TickerUpdatedEvent(ticker("96010.3")));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange).placeOrder(sent.capture());
    assertThat(sent.getValue().limitPrice()).isEqualByComparingTo("96010.5");
    assertThat(sent.getValue().stopLossPrice()).isEqualByComparingTo("95010.5");
    assertThat(sent.getValue().takeProfitPrice()).isEqualByComparingTo("99010.5");
    assertThat(trade.status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trades.events)
        .extracting(e -> e.type())
        .containsExactly(
            TradeEventType.PRICE_ALIGNED, TradeEventType.SENT, TradeEventType.ACCEPTED);
  }

  @Test
  void judgesATestnetTradeOnTheRealMarketWithABackstopOnDelta() {
    // ADR-0113: the real market is at 96,050 now, the testnet at 96,010.5: shift -39.5.
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));
    prices.onTicker(new TickerUpdatedEvent(ticker("96010.5")));
    BracketOrderPlacer judged = realMarketPlacer("96050", TradingCosts.none());

    ManagedTrade trade = judged.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    ArgumentCaptor<OrderRequest> sent = ArgumentCaptor.forClass(OrderRequest.class);
    verify(exchange).placeOrder(sent.capture());
    assertThat(sent.getValue().limitPrice()).isEqualByComparingTo("95960.5");
    // The app watches 94,960.5 and 98,960.5; Delta's own orders sit 0.15% further out.
    assertThat(trade.stopPrice()).isEqualByComparingTo("94960.5");
    assertThat(trade.takeProfitPrice()).isEqualByComparingTo("98960.5");
    assertThat(sent.getValue().stopLossPrice()).isEqualByComparingTo("94818");
    assertThat(sent.getValue().takeProfitPrice()).isEqualByComparingTo("99109");
    assertThat(trades.priceShiftOf(trade.id())).contains(new BigDecimal("-39.5"));
    assertThat(trades.events)
        .anyMatch(e -> e.detail().contains("the real market's live price"))
        .anyMatch(e -> e.detail().contains("watched on the real market"));
  }

  @Test
  void noShiftIsRecordedOnTheRealAccount() {
    when(exchange.isTestnet()).thenReturn(false);
    BracketOrderPlacer judged = realMarketPlacer("96050", TradingCosts.none());

    judged.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE);

    verify(exchange, never()).placeOrder(any()); // live trading is off in these settings
    assertThat(trades.priceShiftOf(1)).isEmpty();
  }

  @Test
  void feesAndSlippageAreCountedInTheSize() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));
    TradingCosts costs =
        new TradingCosts(
            new BigDecimal("18"),
            java.util.Map.of(
                "BTCUSD",
                new TradingCosts.SymbolCost(new BigDecimal("0.05"), new BigDecimal("10"))));
    BracketOrderPlacer withCosts = realMarketPlacer(null, costs);

    ManagedTrade trade = withCosts.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    // 50 USD budget; per contract (1,000 stop + 113.28 fees + 10 slippage) x 0.001 = 1.12 -> 44.
    assertThat(trade.contracts()).isEqualTo(44);
    assertThat(trades.events).anyMatch(e -> e.detail().contains("123.28 points of fees"));
  }

  @Test
  void skipsWhenTheTestnetPriceIsNotFollowingTheRealMarket() {
    prices.onTicker(new TickerUpdatedEvent(ticker("97000")));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("away from the real market");
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void neverMovesThePlanOnARealExchange() {
    when(exchange.isTestnet()).thenReturn(false);
    prices.onTicker(new TickerUpdatedEvent(ticker("96010")));

    assertThat(placer.align(longSignal()).shift()).isZero();
  }

  @Test
  void neverSendsToARealMoneyExchangeWhileLiveTradingIsOff() {
    when(exchange.isTestnet()).thenReturn(false);

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void rejectsATradeTooSmallForTheBalance() {
    when(exchange.getBalance("USD")).thenReturn(new BigDecimal("100"));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("too small");
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void retriesAFailedBalanceReadInsteadOfSkippingTheTrade() {
    // ADR-0053: four trades were skipped on 11 Dec 2026 by one failed balance read each.
    when(exchange.getBalance("USD"))
        .thenThrow(new IllegalStateException("503"))
        .thenReturn(new BigDecimal("10000"));
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade = noPausePlacer().place(longSignal(), 41, USER, bd("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trade.contracts()).isEqualTo(50);
  }

  @Test
  void usesARecentBalanceWhenDeltaDoesNotAnswer() {
    WalletEquity wallet =
        new WalletEquity(exchange, TradingProperties.defaults(), clock, Duration.ZERO);
    wallet.fresh(); // read a minute ago by the discipline check, say
    when(exchange.getBalance("USD")).thenThrow(new IllegalStateException("503"));
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade =
        placerWith(wallet, TradingProperties.defaults())
            .place(longSignal(), 41, USER, bd("0.5"), FIVE)
            .get();

    assertThat(trade.status()).isEqualTo(TradeStatus.WAITING_FOR_ENTRY);
    assertThat(trade.equityAtEntry()).isEqualByComparingTo("10000");
  }

  @Test
  void stillSkipsWhenNoBalanceWasEverRead() {
    when(exchange.getBalance("USD")).thenThrow(new IllegalStateException("503"));

    ManagedTrade trade = noPausePlacer().place(longSignal(), 41, USER, bd("0.5"), FIVE).get();

    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("balance");
    verify(exchange, never()).placeOrder(any());
  }

  @Test
  void leavesRoomForTheMarginOfTradesAlreadyOpen() {
    // ADR-0053: Delta refused a gold order (insufficient_margin) while a Bitcoin trade was open.
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.FILLED));
    placer.place(longSignal(), 41, USER, bd("0.5"), FIVE); // 50 contracts open = 4,800 notional

    ManagedTrade second = placer.place(longSignal(), 42, USER, bd("10"), FIVE).get();

    // 10% risk would be 1,000 contracts; usable margin 90% of 10,000 = 9,000, minus 960 held by
    // the open trade at 5x = 8,040, x 5 = 40,200 notional / 96 per contract = 418 contracts.
    assertThat(second.contracts()).isEqualTo(418);
  }

  @Test
  void skipsWhenOpenTradesHoldAllTheMargin() {
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.FILLED));
    placer.place(longSignal(), 41, USER, bd("100"), FIVE); // fills the whole usable margin

    ManagedTrade second = placer.place(longSignal(), 42, USER, bd("0.5"), FIVE).get();

    assertThat(second.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(second.note()).contains("margin");
  }

  /** The placer with a wallet that retries without pausing. */
  private BracketOrderPlacer noPausePlacer() {
    return placerWith(
        new WalletEquity(exchange, TradingProperties.defaults(), clock, Duration.ZERO),
        TradingProperties.defaults());
  }

  /** A placer with this wallet and settings. */
  private BracketOrderPlacer placerWith(WalletEquity wallet, TradingProperties properties) {
    BracketOrderPlacer configured =
        new BracketOrderPlacer(
            exchange,
            sync,
            trades,
            new PositionSizer(),
            wallet,
            prices,
            properties,
            clock,
            ExchangeOwner.of(USER),
            (u, entry) -> {
              entry.run();
              return true;
            });
    return configured;
  }

  private static BigDecimal bd(String value) {
    return new BigDecimal(value);
  }

  /** A long BTC plan: entry 96,000, stop 95,000 (1R = 1,000), target 99,000 (3R). */
  static Decision longSignal() {
    return longSignal(SetupType.TREND_PULLBACK);
  }

  /** The same signal of another kind of setup. */
  static Decision longSignal(SetupType setup) {
    TradeLevels levels =
        new TradeLevels(
            new BigDecimal("96000"),
            new BigDecimal("95000"),
            new BigDecimal("97000"),
            new BigDecimal("98000"),
            new BigDecimal("99000"),
            new BigDecimal("1000"),
            new BigDecimal("3"),
            null);
    TradeSignal signal =
        new TradeSignal(
            Direction.LONG,
            setup,
            4,
            levels,
            null,
            new BigDecimal("10000"),
            SignalTracking.created(),
            null);
    return new Decision(
        9L,
        "BTCUSD",
        Timeframe.H1,
        CANDLE,
        NOW,
        new BigDecimal("96000"),
        null,
        null,
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        null,
        null,
        null,
        signal);
  }

  /** The exchange's answer for the entry. */
  private static ExchangeOrder accepted(OrderState state) {
    boolean filled = state == OrderState.FILLED;
    return new ExchangeOrder(
        777,
        "tp-41",
        "BTCUSD",
        OrderSide.BUY,
        OrderType.LIMIT,
        50,
        filled ? 0 : 50,
        new BigDecimal("96000"),
        state,
        NOW,
        filled ? new BigDecimal("95990") : null,
        null,
        false,
        null);
  }

  /** A price update. */
  private static Ticker ticker(String mark) {
    return new Ticker("BTCUSD", new BigDecimal(mark), new BigDecimal(mark), null, null, null, NOW);
  }

  /** A placer with real-market prices (empty when {@code real} is null) and the given costs. */
  private BracketOrderPlacer realMarketPlacer(String real, TradingCosts costs) {
    RealMarketFrame frame =
        new RealMarketFrame(
            symbol -> Optional.ofNullable(real).map(BigDecimal::new),
            prices,
            trades,
            RealMarketExitSettings.defaults());
    return new BracketOrderPlacer(
        exchange,
        sync,
        trades,
        new PositionSizer(),
        new WalletEquity(exchange, TradingProperties.defaults(), clock),
        prices,
        TradingProperties.defaults(),
        clock,
        ExchangeOwner.of(USER),
        (u, entry) -> {
          entry.run();
          return true;
        },
        frame,
        costs);
  }

  @Test
  void entryThatExpiresDuringWalletReadIsNeverSubmitted() {
    Clock moving = mock(Clock.class);
    when(moving.instant()).thenReturn(CANDLE.plusSeconds(7199));
    placer = placerWith(TradingProperties.defaults(), moving);
    when(exchange.getBalance("USD"))
        .thenAnswer(call -> {
          when(moving.instant()).thenReturn(CANDLE.plusSeconds(7200));
          return new BigDecimal("10000");
        });
    when(exchange.placeOrder(any())).thenReturn(accepted(OrderState.OPEN));

    ManagedTrade trade = placer.place(longSignal(), 41, USER, new BigDecimal("0.5"), FIVE).get();

    verify(exchange, never()).placeOrder(any());
    assertThat(trade.status()).isEqualTo(TradeStatus.REJECTED);
    assertThat(trade.note()).contains("expired");
  }

  /** A placer with other settings. */
  private BracketOrderPlacer placerWith(TradingProperties properties) {
    return placerWith(properties, clock);
  }

  private BracketOrderPlacer placerWith(TradingProperties properties, Clock c) {
    BracketOrderPlacer configured =
        new BracketOrderPlacer(
            exchange,
            sync,
            trades,
            new PositionSizer(),
            new WalletEquity(exchange, properties, c),
            prices,
            properties,
            c,
            ExchangeOwner.of(USER),
            (u, entry) -> {
              entry.run();
              return true;
            });
    return configured;
  }

  /** The default settings without moving plans to the exchange's price. */
  private static TradingProperties withoutAlignment() {
    TradingProperties d = TradingProperties.defaults();
    return new TradingProperties(
        d.liveEnabled(),
        d.settlementAsset(),
        d.confirmAfter(),
        d.giveUpAfter(),
        d.equityCacheFor(),
        d.requireExchangeStop(),
        false,
        d.maxPriceGapPct(),
        d.balanceFallbackFor(),
        d.marginUse(),
        d.entryLockWait());
  }
}
