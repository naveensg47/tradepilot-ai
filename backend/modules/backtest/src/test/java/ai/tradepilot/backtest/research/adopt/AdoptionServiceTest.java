package ai.tradepilot.backtest.research.adopt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.SearchResult;
import ai.tradepilot.backtest.research.search.StrategySearchRepository;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.signal.style.TradeTypeSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * R14: every adoption and retirement leaves a record line saying who made it, from which search and
 * research rules, and why; a refused adoption leaves none.
 */
class AdoptionServiceTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-12-17T06:30:00Z");

  private final AdoptedStrategyRepository adopted = mock(AdoptedStrategyRepository.class);
  private final StrategySearchRepository searches = mock(StrategySearchRepository.class);
  private final StrategyTrialRepository trials = mock(StrategyTrialRepository.class);
  private final List<AdoptionRecord> lines = new ArrayList<>();
  private final AdoptionRecordRepository records =
      new AdoptionRecordRepository() {
        @Override
        public AdoptionRecord append(UUID userId, AdoptionRecord record) {
          lines.add(record);
          return record;
        }

        @Override
        public List<AdoptionRecord> newest(UUID userId, int limit) {
          return List.copyOf(lines);
        }

        @Override
        public Optional<AdoptionActor> adoptedBy(UUID userId, long adoptedStrategyId) {
          return lines.reversed().stream()
              .filter(l ->
                  l.adoptedStrategyId() == adoptedStrategyId
                      && AdoptionRecord.ADOPTED.equals(l.action()))
              .map(AdoptionRecord::actor)
              .findFirst();
        }
      };
  private final AdoptionService service = service(3);

  /** The service with trials of some days. */
  private AdoptionService service(int trialDays) {
    return new AdoptionService(
        adopted,
        searches,
        records,
        trials,
        new TrialSettings(trialDays, 2),
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @BeforeEach
  void setUp() {
    StrategySearchRun found = run(Verdict.HELD_UP);
    when(searches.find(USER, 77L)).thenReturn(Optional.of(found));
  }

  @Test
  void aManualPickIsKnownAsTheTraders() {
    when(adopted.active(USER)).thenReturn(List.of());
    when(adopted.save(eq(USER), eq(77L), any(), eq(null), eq(NOW)))
        .thenReturn(strategy(9, "better", null));

    service.adopt(USER, 77L, "better");

    assertThat(service.chosenByTrader(USER, 9L)).isTrue();
    assertThat(service.chosenByTrader(USER, 4L)).isFalse();
  }

  @Test
  void aStrategyOfATypeItsMarketDoesNotTakeIsRefused() {
    service.useTradeTypes(
        new TradeTypeSettings(true, List.of(), Map.of("BTCUSD", List.of(TradingStyle.SWING))));

    assertThatThrownBy(() -> service.adopt(USER, 77L, "better"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Intraday trades are off");
    assertThat(lines).isEmpty();
  }

  @Test
  void theTradersAdoptionRecordsWhatItReplacedAndWhatItAdopted() {
    when(adopted.active(USER)).thenReturn(List.of(strategy(4, "old", null)));
    when(adopted.save(eq(USER), eq(77L), any(), eq(null), eq(NOW)))
        .thenReturn(strategy(9, "better", null));

    service.adopt(USER, 77L, "better");

    assertThat(lines)
        .extracting(
            AdoptionRecord::action, AdoptionRecord::adoptedStrategyId, AdoptionRecord::actor)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("RETIRED", 4L, AdoptionActor.TRADER),
            org.assertj.core.groups.Tuple.tuple("ADOPTED", 9L, AdoptionActor.TRADER));
    AdoptionRecord added = lines.get(1);
    assertThat(added.searchId()).isEqualTo(77L);
    assertThat(added.candidateId()).isEqualTo("better");
    assertThat(added.rulesVersion()).isEqualTo("research-v2");
    assertThat(added.recordedAt()).isEqualTo(NOW);
    assertThat(lines.get(0).searchId()).as("a retirement names no search").isNull();
  }

  @Test
  void theHealthCheckIsRecordedAsTheActorWithItsReason() {
    when(adopted.active(USER)).thenReturn(List.of());
    when(adopted.save(eq(USER), eq(77L), any(), eq(null), eq(NOW)))
        .thenReturn(strategy(9, "better", null));

    service.adopt(USER, 77L, "better", AdoptionActor.HEALTH_CHECK, "Daily health check: broken.");

    assertThat(lines)
        .singleElement()
        .satisfies(l -> {
          assertThat(l.actor()).isEqualTo(AdoptionActor.HEALTH_CHECK);
          assertThat(l.reason()).isEqualTo("Daily health check: broken.");
        });
  }

  @Test
  void aNewStrategyStartsOnTrialWhoeverPickedIt() {
    when(adopted.active(USER)).thenReturn(List.of());
    when(adopted.save(eq(USER), eq(77L), any(), eq(null), eq(NOW)))
        .thenReturn(strategy(9, "better", null), strategy(10, "better", null));

    service.adopt(USER, 77L, "better");
    service.adopt(USER, 77L, "better", AdoptionActor.HEALTH_CHECK, "Daily health check: broken.");

    Instant ends = Instant.parse("2026-12-20T06:30:00Z");
    verify(trials).start(9L, NOW, ends);
    verify(trials).start(10L, NOW, ends);
  }

  @Test
  void aStrategyThatTradedHereBeforeOrTrialsSwitchedOffMeansNoTrial() {
    AdoptedStrategy known = strategy(9, "better", null);
    when(adopted.active(USER)).thenReturn(List.of());
    when(adopted.save(eq(USER), eq(77L), any(), eq(null), eq(NOW))).thenReturn(known);
    service(0).adopt(USER, 77L, "better");
    when(trials.tradedBefore(USER, known)).thenReturn(true);
    service.adopt(USER, 77L, "better");

    verify(trials, never()).start(anyLong(), any(), any());
  }

  @Test
  void aRefusedAdoptionLeavesNoRecord() {
    StrategySearchRun failed = run(Verdict.FAILED);
    when(searches.find(USER, 78L)).thenReturn(Optional.of(failed));
    assertThatThrownBy(() -> service.adopt(USER, 78L, "better"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(lines).isEmpty();
    verify(adopted, never()).retireActive(any(), any(), any(), any());
  }

  @Test
  void retiringAPlaybookRecordsEveryPart() {
    when(adopted.active(USER))
        .thenReturn(
            List.of(strategy(4, "t", "pb1"), strategy(5, "r", "pb1"), strategy(6, "x", null)));
    when(adopted.retire(USER, 4L, NOW)).thenReturn(true);

    assertThat(service.retire(USER, 4L)).isTrue();

    assertThat(lines).extracting(AdoptionRecord::adoptedStrategyId).containsExactly(4L, 5L);
    assertThat(lines).allMatch(l -> l.action().equals("RETIRED"));
  }

  @Test
  void retiringNothingRecordsNothing() {
    when(adopted.active(USER)).thenReturn(List.of());
    when(adopted.retire(eq(USER), anyLong(), any())).thenReturn(false);
    assertThat(service.retire(USER, 4L)).isFalse();
    assertThat(lines).isEmpty();
  }

  /** A finished search with one candidate, run under research-v2. */
  private static StrategySearchRun run(Verdict verdict) {
    SliceStats s = new SliceStats(20, 12, 60, 8, 0.4, 2.0, 2, 2, 8, 2);
    CandidateResult c =
        new CandidateResult(
            "better",
            "BTCUSD",
            TradingStyle.INTRADAY,
            SetupFamily.TREND_DIP,
            Map.of("trend", 50, "level", 40),
            "15m",
            8,
            25,
            0,
            24,
            s,
            s,
            s,
            3,
            3,
            verdict,
            List.of(),
            null,
            false,
            List.of(),
            null);
    StrategySearchRun run = mock(StrategySearchRun.class);
    when(run.result())
        .thenReturn(
            new SearchResult(List.of(), List.of(), 1, List.of(c), 1, List.of(), "research-v2"));
    when(run.id()).thenReturn(77L);
    return run;
  }

  /** An adoption in use. */
  private static AdoptedStrategy strategy(long id, String candidate, String playbook) {
    return new AdoptedStrategy(
        id,
        "BTCUSD",
        TradingStyle.INTRADAY,
        SetupFamily.TREND_DIP,
        Timeframe.M15,
        Map.of(),
        BigDecimal.ONE,
        BigDecimal.TEN,
        BigDecimal.ZERO,
        24,
        candidate,
        NOW,
        playbook == null ? null : ai.tradepilot.common.strategy.PlaybookRegime.TRENDING,
        false,
        playbook);
  }
}
