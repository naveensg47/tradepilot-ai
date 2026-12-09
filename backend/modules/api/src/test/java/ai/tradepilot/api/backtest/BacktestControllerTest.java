package ai.tradepilot.api.backtest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.backtest.BacktestBusyException;
import ai.tradepilot.backtest.BacktestRun;
import ai.tradepilot.backtest.BacktestService;
import ai.tradepilot.backtest.BacktestSource;
import ai.tradepilot.backtest.engine.BacktestMetrics;
import ai.tradepilot.backtest.engine.BacktestResult;
import ai.tradepilot.backtest.engine.EquityPoint;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link BacktestController} with a mocked service. */
class BacktestControllerTest {

  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Principal PRINCIPAL = USER::toString;
  private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

  private final BacktestService service = mock(BacktestService.class);
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc = MockMvcBuilders.standaloneSetup(new BacktestController(service)).build();
    when(service.version(any(Long.class))).thenReturn(Optional.empty());
  }

  @Test
  void runsABacktestAndAnswersWithItsTrades() throws Exception {
    when(service.run(
            eq(USER),
            argThat(r -> r.symbol().equals("BTCUSD") && r.source() == BacktestSource.CODE_RULES)))
        .thenReturn(run(7));

    mvc.perform(
            post("/api/v1/backtests")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"symbol\":\"BTCUSD\",\"days\":30,\"source\":\"CODE_RULES\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.summary.id").value(7))
        .andExpect(jsonPath("$.summary.timeframe").value("15m"))
        .andExpect(jsonPath("$.summary.metrics.startingEquity").value(10000))
        .andExpect(jsonPath("$.result.equityCurve.length()").value(1));
  }

  @Test
  void explainsWhyARunCannotStart() throws Exception {
    when(service.run(eq(USER), any()))
        .thenThrow(new IllegalArgumentException("Unknown instrument"));
    mvc.perform(
            post("/api/v1/backtests")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"symbol\":\"X\"}"))
        .andExpect(status().isBadRequest());

    when(service.run(eq(USER), any())).thenThrow(new BacktestBusyException());
    mvc.perform(
            post("/api/v1/backtests")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"symbol\":\"BTCUSD\"}"))
        .andExpect(status().isConflict());

    when(service.run(eq(USER), any())).thenThrow(new IllegalStateException("Only 10 candles"));
    mvc.perform(
            post("/api/v1/backtests")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"symbol\":\"BTCUSD\"}"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void listsPastRunsAndReopensOne() throws Exception {
    when(service.recent(USER, 20)).thenReturn(List.of(run(7)));
    when(service.find(USER, 7)).thenReturn(Optional.of(run(7)));
    when(service.find(USER, 8)).thenReturn(Optional.empty());

    mvc.perform(get("/api/v1/backtests").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].symbol").value("BTCUSD"));
    mvc.perform(get("/api/v1/backtests/7").principal(PRINCIPAL)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/backtests/8").principal(PRINCIPAL)).andExpect(status().isNotFound());
  }

  /** A stored run with no trades. */
  private static BacktestRun run(long id) {
    BigDecimal equity = new BigDecimal("10000");
    List<EquityPoint> curve = List.of(new EquityPoint(NOW, equity));
    BacktestMetrics metrics = BacktestMetrics.of(List.of(), equity, curve);
    return new BacktestRun(
        id,
        USER,
        1,
        "BTCUSD",
        Timeframe.M15,
        BacktestSource.CODE_RULES,
        NOW.minusSeconds(86_400),
        NOW,
        equity,
        null,
        metrics,
        new BacktestResult(metrics, List.of(), curve, 0, Map.of(), 0),
        5,
        NOW);
  }
}
