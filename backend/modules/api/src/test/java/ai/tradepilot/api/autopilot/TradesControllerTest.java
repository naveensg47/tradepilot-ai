package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.autopilot.TradingProperties;
import ai.tradepilot.execution.autopilot.WalletEquity;
import ai.tradepilot.execution.manager.ExitPlan;
import ai.tradepilot.execution.manager.ManagementStage;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.execution.manager.TradeManager;
import ai.tradepilot.execution.precheck.PreTradeCheckRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.risk.quality.SetupGrade;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.style.SignalTypes;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link TradesController} with mocked modules. */
class TradesControllerTest {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Principal PRINCIPAL = USER::toString;
  static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final TradeRepository trades = mock(TradeRepository.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final WalletEquity wallet = mock(WalletEquity.class);
  private final TradeManagementRepository plans = mock(TradeManagementRepository.class);
  private final TradeManager manager = mock(TradeManager.class);
  private final PreTradeCheckRepository checks = mock(PreTradeCheckRepository.class);
  private final SignalTypes signalTypes = mock(SignalTypes.class);
  private final StrategyBasisReader strategies = mock(StrategyBasisReader.class);
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    when(exchange.isTestnet()).thenReturn(true);
    when(exchange.exchangeId()).thenReturn("delta-india");
    when(exchange.tradingConfigured()).thenReturn(true);
    when(accounts.modeOf(USER)).thenReturn(TradingMode.PAPER);
    when(accounts.exchangeBlocker(USER)).thenReturn(Optional.empty());
    when(accounts.designatedOwner()).thenReturn(Optional.of(USER));
    mvc =
        MockMvcBuilders.standaloneSetup(
                new TradesController(
                    accounts,
                    trades,
                    exchange,
                    wallet,
                    TradingProperties.defaults(),
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    plans,
                    manager,
                    checks,
                    signalTypes,
                    strategies))
            .build();
  }

  private static final Instant FROM = Instant.parse("2026-12-20T18:30:00Z");
  private static final Instant TO = Instant.parse("2026-12-21T18:30:00Z");

  @Test
  void listsTheTradesOfADay() throws Exception {
    when(trades.recent(USER, null, new TimeRange(FROM, TO), 200)).thenReturn(List.of(trade(USER)));

    mvc.perform(
            get("/api/v1/autopilot/trades?limit=200&from=2026-12-20T18:30:00Z&to=2026-12-21T18:30:00Z")
                .principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1));
    mvc.perform(
            get("/api/v1/autopilot/trades?from=2026-12-21T18:30:00Z&to=2026-12-20T18:30:00Z")
                .principal(PRINCIPAL))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/autopilot/trades?from=yesterday").principal(PRINCIPAL))
        .andExpect(status().isBadRequest());
  }

  @Test
  void showsTheModeAndWhetherExchangeOrdersArePossible() throws Exception {
    mvc.perform(get("/api/v1/autopilot/mode").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mode").value("PAPER"))
        .andExpect(jsonPath("$.exchangeAvailable").value(true))
        .andExpect(jsonPath("$.testnet").value(true));
  }

  @Test
  void aBlockedSwitchAnswersConflictWithTheReason() throws Exception {
    doThrow(new IllegalStateException("No Delta API key is set up yet."))
        .when(accounts)
        .setMode(any(), any());

    mvc.perform(
            put("/api/v1/autopilot/mode")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"EXCHANGE\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void anUnknownModeIsABadRequest() throws Exception {
    mvc.perform(
            put("/api/v1/autopilot/mode")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"YOLO\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void listsTradesWithPricesAsText() throws Exception {
    when(trades.recent(USER, null, TimeRange.ANY, 50)).thenReturn(List.of(trade(USER)));

    mvc.perform(get("/api/v1/autopilot/trades").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].status").value("WAITING_FOR_ENTRY"))
        .andExpect(jsonPath("$[0].stopPrice").value("95000"))
        .andExpect(jsonPath("$[0].setupGrade").doesNotExist());
  }

  @Test
  void showsTheTradeTypeAndTheTargetsMovedWithTheEntry() throws Exception {
    ManagedTrade t = trade(USER);
    when(trades.recent(USER, null, TimeRange.ANY, 50)).thenReturn(List.of(t));
    // The signal planned the entry 100 points lower; testnet alignment moved the trade up by 100.
    when(signalTypes.byDecision(List.of(t.decisionId())))
        .thenReturn(
            Map.of(
                t.decisionId(),
                new SignalTypes.SignalType(
                    TradingStyle.SWING,
                    false,
                    Timeframe.H1,
                    t.plannedEntry().subtract(new BigDecimal("100")),
                    new BigDecimal("96900"),
                    new BigDecimal("97900"),
                    new BigDecimal("98900"))));

    mvc.perform(get("/api/v1/autopilot/trades").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].tradeType").value("SWING"))
        .andExpect(jsonPath("$[0].tradeTypeInferred").value(false))
        .andExpect(jsonPath("$[0].tradeTypeChart").value("1h"))
        .andExpect(jsonPath("$[0].target1").value("97000"))
        .andExpect(jsonPath("$[0].target2").value("98000"))
        .andExpect(jsonPath("$[0].target3").value("99000"));
  }

  @Test
  void saysWhichStrategyATradeIsBasedOnAndWhy() throws Exception {
    ManagedTrade t = trade(USER);
    when(trades.recent(USER, null, TimeRange.ANY, 50)).thenReturn(List.of(t));
    when(strategies.byDecision(List.of(t.decisionId())))
        .thenReturn(
            Map.of(
                t.decisionId(),
                StrategyBasis.of(
                    SetupType.BREAK_RETEST,
                    StrategyBasis.Origin.AI_READ,
                    "Buying: the old ceiling holds.")));

    mvc.perform(get("/api/v1/autopilot/trades").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].strategy.name").value("Break and retest"))
        .andExpect(jsonPath("$[0].strategy.origin").value("AI_READ"))
        .andExpect(jsonPath("$[0].strategy.originText").value("AI market read"))
        .andExpect(jsonPath("$[0].strategy.reason").value("Buying: the old ceiling holds."));
  }

  @Test
  void aTradeWithoutAKnownTypeHasNoType() throws Exception {
    when(trades.recent(USER, null, TimeRange.ANY, 50)).thenReturn(List.of(trade(USER)));

    mvc.perform(get("/api/v1/autopilot/trades").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].tradeType").doesNotExist())
        .andExpect(jsonPath("$[0].target1").doesNotExist());
  }

  @Test
  void showsTheSetupGradeTheTradeWasSizedBy() throws Exception {
    ManagedTrade t = trade(USER);
    when(trades.recent(USER, null, TimeRange.ANY, 50)).thenReturn(List.of(t));
    when(checks.gradeOf(t.preTradeCheckId())).thenReturn(Optional.of(SetupGrade.STANDARD));

    mvc.perform(get("/api/v1/autopilot/trades").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].setupGrade").value("STANDARD"));
  }

  @Test
  void showsWhereTheTradeManagerHasTheTrade() throws Exception {
    ManagedTrade t = trade(USER);
    when(trades.recent(USER, null, TimeRange.ANY, 50)).thenReturn(List.of(t));
    when(plans.find(t.id()))
        .thenReturn(
            Optional.of(
                new TradeManagement(
                    t.id(),
                    Timeframe.M15,
                    new BigDecimal("97000"),
                    null,
                    new BigDecimal("300"),
                    ExitPlan.STANDARD,
                    ManagementStage.BREAK_EVEN,
                    new BigDecimal("96096"),
                    25,
                    new BigDecimal("97100"),
                    25,
                    NOW,
                    null,
                    NOW.plusSeconds(3600),
                    null,
                    null,
                    null,
                    null,
                    0,
                    NOW)));

    mvc.perform(get("/api/v1/autopilot/trades").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].plan.stage").value("BREAK_EVEN"))
        .andExpect(jsonPath("$[0].plan.stopNow").value("96096"))
        .andExpect(jsonPath("$[0].plan.openContracts").value(25));
  }

  @Test
  void closesATradeByHand() throws Exception {
    when(manager.closeByHand(USER, 5)).thenReturn("A market order to close the trade was sent.");

    mvc.perform(post("/api/v1/autopilot/trades/5/close").principal(PRINCIPAL))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.message").value("A market order to close the trade was sent."));
  }

  @Test
  void closingAFinishedTradeIsAConflict() throws Exception {
    when(manager.closeByHand(USER, 5)).thenThrow(new IllegalStateException("Already closed."));

    mvc.perform(post("/api/v1/autopilot/trades/5/close").principal(PRINCIPAL))
        .andExpect(status().isConflict());
  }

  @Test
  void anotherAccountsTradeIsNotFound() throws Exception {
    when(trades.find(5)).thenReturn(Optional.of(trade(UUID.randomUUID())));

    mvc.perform(get("/api/v1/autopilot/trades/5").principal(PRINCIPAL))
        .andExpect(status().isNotFound());
  }

  @Test
  void showsLivePositionsAndBracketLegs() throws Exception {
    when(wallet.fresh()).thenReturn(new BigDecimal("5000.5"));
    when(exchange.getPositions())
        .thenReturn(
            List.of(
                new Position("BTCUSD", 50, new BigDecimal("96000")),
                new Position("XAUTUSD", 0, null)));
    when(exchange.getOpenOrders())
        .thenReturn(
            List.of(
                new ExchangeOrder(
                    8,
                    null,
                    "BTCUSD",
                    OrderSide.SELL,
                    OrderType.MARKET,
                    50,
                    50,
                    null,
                    OrderState.PENDING,
                    NOW,
                    null,
                    null,
                    true,
                    StopKind.STOP_LOSS)));

    mvc.perform(get("/api/v1/autopilot/exchange").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.balance").value("5000.5"))
        .andExpect(jsonPath("$.positions.length()").value(1))
        .andExpect(jsonPath("$.positions[0].side").value("LONG"))
        .andExpect(jsonPath("$.orders[0].kind").value("STOP_LOSS"));
  }

  @Test
  void deniesWalletWhenAnotherAccountOwnsTheExchange() throws Exception {
    when(accounts.designatedOwner()).thenReturn(Optional.of(UUID.randomUUID()));
    mvc.perform(get("/api/v1/autopilot/exchange").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.positions").isEmpty());
    org.mockito.Mockito.verifyNoInteractions(wallet);
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).getPositions();
  }

  @Test
  void explainsAnUnreachableExchange() throws Exception {
    when(wallet.fresh()).thenThrow(new IllegalStateException("timeout"));

    mvc.perform(get("/api/v1/autopilot/exchange").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.error").value("Could not reach Delta just now. Try again in a moment."));
  }

  /** A trade waiting for entry. */
  private static ManagedTrade trade(UUID owner) {
    return new ManagedTrade(
        5L,
        1,
        9,
        owner,
        "BTCUSD",
        Direction.LONG,
        TradeStatus.WAITING_FOR_ENTRY,
        "tp-1",
        777L,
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
        NOW.plusSeconds(3600),
        NOW,
        null,
        null,
        NOW);
  }
}
