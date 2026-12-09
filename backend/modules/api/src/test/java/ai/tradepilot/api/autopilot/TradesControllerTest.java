package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.autopilot.TradingProperties;
import ai.tradepilot.execution.autopilot.WalletEquity;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    when(exchange.isTestnet()).thenReturn(true);
    when(exchange.exchangeId()).thenReturn("delta-india");
    when(exchange.tradingConfigured()).thenReturn(true);
    when(accounts.modeOf(USER)).thenReturn(TradingMode.PAPER);
    when(accounts.exchangeBlocker(USER)).thenReturn(Optional.empty());
    when(accounts.exchangeAccount()).thenReturn(Optional.of(USER));
    mvc =
        MockMvcBuilders.standaloneSetup(
                new TradesController(
                    accounts,
                    trades,
                    exchange,
                    wallet,
                    TradingProperties.defaults(),
                    Clock.fixed(NOW, ZoneOffset.UTC)))
            .build();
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
    when(trades.recent(USER, 50)).thenReturn(List.of(trade(USER)));

    mvc.perform(get("/api/v1/autopilot/trades").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].status").value("WAITING_FOR_ENTRY"))
        .andExpect(jsonPath("$[0].stopPrice").value("95000"));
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
