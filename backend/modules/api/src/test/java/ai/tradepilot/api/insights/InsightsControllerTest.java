package ai.tradepilot.api.insights;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.precheck.PreTradeCheck;
import ai.tradepilot.execution.precheck.PreTradeCheckRepository;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.Veto;
import ai.tradepilot.risk.discipline.VetoCode;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.tracker.SignalTrackingRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link InsightsController} with a mocked repository. */
class InsightsControllerTest {

  private static final Instant OPEN = Instant.parse("2026-12-07T09:00:00Z");
  private final DecisionRepository repository = mock(DecisionRepository.class);
  private final SignalTrackingRepository tracking = mock(SignalTrackingRepository.class);
  private final StrategyBasisReader strategies = mock(StrategyBasisReader.class);
  private final TradeRepository trades = mock(TradeRepository.class);
  private final PreTradeCheckRepository checks = mock(PreTradeCheckRepository.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new InsightsController(repository, tracking, strategies, trades, checks))
          .build();

  private static final Instant FROM = Instant.parse("2026-12-20T18:30:00Z");
  private static final Instant TO = Instant.parse("2026-12-21T18:30:00Z");

  @Test
  void listsTheDecisionsOfADay() throws Exception {
    when(repository.findRecentReads(null, null, new TimeRange(FROM, TO), 100))
        .thenReturn(List.of(noSetup()));

    mvc.perform(get("/api/v1/insights/decisions?from=2026-12-20T18:30:00Z&to=2026-12-21T18:30:00Z"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(5));
    mvc.perform(get("/api/v1/insights/decisions?from=2026-12-21T18:30:00Z&to=2026-12-20T18:30:00Z"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void listsSkippedDecisionsWithTheirReason() throws Exception {
    when(repository.findRecentReads("BTCUSD", DecisionOutcome.SKIPPED, TimeRange.ANY, 20))
        .thenReturn(List.of(noSetup()));

    mvc.perform(get("/api/v1/insights/decisions?symbol=btcusd&outcome=skipped&limit=20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].outcome").value("SKIPPED"))
        .andExpect(jsonPath("$[0].skipReason").value("NO_SETUP"))
        .andExpect(jsonPath("$[0].headline").value("Price is extended."))
        .andExpect(jsonPath("$[0].aiSummary").value("Staying out: the price already ran too far."))
        .andExpect(jsonPath("$[0].resultUsd").doesNotExist())
        .andExpect(jsonPath("$[0].strategy").doesNotExist())
        .andExpect(jsonPath("$[0].regime").value("RANGING"));
  }

  @Test
  void detailCarriesTheAiVerdict() throws Exception {
    when(repository.findById(5)).thenReturn(Optional.of(noSetup()));

    mvc.perform(get("/api/v1/insights/decisions/5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.id").value(5))
        .andExpect(jsonPath("$.judgement.reasoning").value("Price is extended."))
        .andExpect(
            jsonPath("$.judgement.summary").value("Staying out: the price already ran too far."))
        .andExpect(jsonPath("$.plan").doesNotExist())
        .andExpect(jsonPath("$.tracker").isEmpty());
  }

  @Test
  void unknownDecisionIsNotFoundAndBadFiltersAreRejected() throws Exception {
    when(repository.findById(9)).thenReturn(Optional.empty());

    mvc.perform(get("/api/v1/insights/decisions/9")).andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/insights/decisions?outcome=maybe")).andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/insights/decisions?limit=0")).andExpect(status().isBadRequest());
  }

  @Test
  void onlyReportedDurationsAppearOnTheList() throws Exception {
    when(repository.findRecentReads("BTCUSD", DecisionOutcome.SKIPPED, TimeRange.ANY, 20))
        .thenReturn(
            List.of(
                noSetup(new AiCallInfo("model", 1, 2, 9100)),
                noSetup(null),
                noSetup(new AiCallInfo("model", 1, 2, -1)),
                noSetup(new AiCallInfo("model", 1, 2, 0))));
    mvc.perform(get("/api/v1/insights/decisions?symbol=btcusd&outcome=skipped&limit=20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].aiLatencyMillis").value(9100))
        .andExpect(jsonPath("$[0].ai").doesNotExist())
        .andExpect(jsonPath("$[1].aiLatencyMillis").doesNotExist())
        .andExpect(jsonPath("$[2].aiLatencyMillis").doesNotExist())
        .andExpect(jsonPath("$[3].aiLatencyMillis").doesNotExist());
  }

  @Test
  void aSignalCarriesTheOwnTradesClosingPriceApartFromThePaperOne() throws Exception {
    UUID user = UUID.randomUUID();
    when(repository.findRecentReads(null, null, TimeRange.ANY, 100))
        .thenReturn(List.of(signal(), noSetup()));
    when(repository.findById(7)).thenReturn(Optional.of(signal()));
    when(trades.byDecisions(user, List.of(7L))).thenReturn(Map.of(7L, closedTrade(user)));
    when(trades.venuesOf(List.of(45L))).thenReturn(Map.of(45L, ExchangeVenue.LIVE));

    mvc.perform(get("/api/v1/insights/decisions").principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].paperExit").value("95400"))
        .andExpect(jsonPath("$[0].trade.id").value(45))
        .andExpect(jsonPath("$[0].trade.venue").value("LIVE"))
        .andExpect(jsonPath("$[0].trade.entryPrice").value("96010"))
        .andExpect(jsonPath("$[0].trade.exitPrice").value("96420.5"))
        .andExpect(jsonPath("$[0].trade.exitReason").value("TRAILING_STOP"))
        .andExpect(jsonPath("$[1].trade").doesNotExist());
    mvc.perform(get("/api/v1/insights/decisions/7").principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.trade.exitPrice").value("96420.5"));

    UUID other = UUID.randomUUID();
    mvc.perform(get("/api/v1/insights/decisions/7").principal(other::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.trade").doesNotExist());
  }

  @Test
  void aSignalSaysWhichRulesStoppedItForThisAccount() throws Exception {
    UUID user = UUID.randomUUID();
    PreTradeCheck blocked =
        new PreTradeCheck(
            3L,
            7,
            user,
            "BTCUSD",
            "LONG",
            47,
            false,
            DisciplineState.ACTIVE,
            List.of(
                new Veto(VetoCode.ALREADY_IN_TRADE, "Already in a BTCUSD trade."),
                new Veto(VetoCode.LOW_SCORE, "Score 47 is below your minimum of 50.")),
            BigDecimal.ZERO,
            OPEN,
            TradingMode.EXCHANGE);
    when(repository.findRecentReads(null, null, TimeRange.ANY, 100))
        .thenReturn(List.of(signal(), noSetup()));
    when(repository.findById(7)).thenReturn(Optional.of(signal()));
    when(checks.byDecisions(user, List.of(7L))).thenReturn(Map.of(7L, blocked));

    mvc.perform(get("/api/v1/insights/decisions").principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].check.allowed").value(false))
        .andExpect(jsonPath("$[0].check.mode").value("EXCHANGE"))
        .andExpect(jsonPath("$[0].check.vetoes[0]").value("ALREADY_IN_TRADE"))
        .andExpect(jsonPath("$[0].check.vetoes[1]").value("LOW_SCORE"))
        .andExpect(jsonPath("$[1].check").doesNotExist());
    mvc.perform(get("/api/v1/insights/decisions/7").principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.check.vetoes[1]").value("LOW_SCORE"));
  }

  /** Trade 45 of decision 7: in at 96,010 and out at 96,420.5 on a trailing stop. */
  private static ManagedTrade closedTrade(UUID user) {
    return new ManagedTrade(
        45L,
        1,
        7,
        user,
        "BTCUSD",
        Direction.LONG,
        TradeStatus.CLOSED,
        "tp-1",
        777L,
        5,
        5,
        new BigDecimal("0.001"),
        new BigDecimal("96000"),
        new BigDecimal("95400"),
        new BigDecimal("97800"),
        new BigDecimal("96010"),
        new BigDecimal("96420.5"),
        new BigDecimal("0.4"),
        new BigDecimal("1.65"),
        new BigDecimal("0.5"),
        new BigDecimal("3"),
        new BigDecimal("1000"),
        ExitReason.TRAILING_STOP,
        null,
        OPEN.plusSeconds(7200),
        OPEN.plusSeconds(3605),
        OPEN.plusSeconds(3700),
        OPEN.plusSeconds(9000),
        OPEN.plusSeconds(9000));
  }

  /** Decision 7: a long signal whose paper trade was stopped out at 95,400. */
  private static Decision signal() {
    TradeSignal plan =
        new TradeSignal(
            Direction.LONG,
            SetupType.TREND_PULLBACK,
            4,
            new TradeLevels(
                new BigDecimal("96000"),
                new BigDecimal("95400"),
                new BigDecimal("96600"),
                new BigDecimal("97200"),
                new BigDecimal("97800"),
                new BigDecimal("600"),
                new BigDecimal("3.0"),
                null),
            new PositionSize(
                83,
                new BigDecimal("49.80"),
                new BigDecimal("7968.00"),
                new BigDecimal("0.80"),
                false),
            new BigDecimal("10000"),
            new SignalTracking(
                SignalStatus.STOPPED,
                0,
                OPEN.plusSeconds(3700),
                OPEN.plusSeconds(8000),
                new BigDecimal("95400"),
                new BigDecimal("-1.00"),
                BigDecimal.ZERO,
                new BigDecimal("-1")),
            null);
    return new Decision(
        7L,
        "BTCUSD",
        Timeframe.H1,
        OPEN,
        OPEN.plusSeconds(3605),
        new BigDecimal("96000"),
        MarketRegime.TRENDING_UP,
        "ADX 31",
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        null,
        null,
        "setup-judge-v1",
        plan);
  }

  private static Decision noSetup() {
    return noSetup(null);
  }

  private static Decision noSetup(AiCallInfo call) {
    return new Decision(
        5L,
        "BTCUSD",
        Timeframe.H1,
        OPEN,
        OPEN.plusSeconds(3605),
        new BigDecimal("96000"),
        MarketRegime.RANGING,
        "ADX 15",
        null,
        null,
        DecisionOutcome.SKIPPED,
        SkipReason.NO_SETUP,
        "Price is extended.",
        new SetupJudgement(
            false,
            null,
            SetupType.NONE,
            1,
            "A pullback",
            "Price is extended.",
            List.of(),
            "Staying out: the price already ran too far."),
        call,
        "setup-judge-v1",
        null);
  }
}
