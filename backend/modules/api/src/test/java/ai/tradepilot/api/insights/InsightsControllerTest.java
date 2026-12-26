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
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.tracker.SignalTrackingRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link InsightsController} with a mocked repository. */
class InsightsControllerTest {

  private static final Instant OPEN = Instant.parse("2026-12-07T09:00:00Z");
  private final DecisionRepository repository = mock(DecisionRepository.class);
  private final SignalTrackingRepository tracking = mock(SignalTrackingRepository.class);
  private final StrategyBasisReader strategies = mock(StrategyBasisReader.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new InsightsController(repository, tracking, strategies))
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
