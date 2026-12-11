package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeRepository;
import ai.tradepilot.signal.ailed.ReadyTradeStatus;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SkipReason;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V24 {@code ready_trade} and its repository against a real database, and
 * the AI's ready trades and own plan surviving the decision's JSONB round trip (ADR-0037,
 * ADR-0039).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcReadyTradeRepositoryIT {

  private static final Instant OPEN = Instant.parse("2026-12-11T14:10:00Z");

  @Autowired private DecisionRepository decisions;
  @Autowired private ReadyTradeRepository repository;

  @Test
  void armsClosesOnceAndLinksTheFiredDecision() {
    ReadyTrade idea =
        new ReadyTrade(
            Direction.LONG,
            SetupType.BREAKOUT,
            4,
            4012,
            4004,
            4020,
            4028,
            0,
            45,
            "Buy a break above the range top.");
    Decision read = decisions.save(read(idea, OPEN));
    Decision loaded = decisions.findById(read.id()).orElseThrow();
    assertThat(loaded.judgement().readyTrades()).containsExactly(idea);
    assertThat(loaded.judgement().plan()).isNull();

    ArmedTrade armed =
        repository.save(
            new ArmedTrade(
                null, "XAUTUSD", read.id(), idea, 4, 6.5, 4005, OPEN, OPEN.plusSeconds(2700)));
    assertThat(repository.findWaiting()).extracting(ArmedTrade::id).contains(armed.id());

    assertThat(repository.close(armed.id(), ReadyTradeStatus.FIRED, "trigger", OPEN)).isTrue();
    assertThat(repository.close(armed.id(), ReadyTradeStatus.EXPIRED, "late", OPEN))
        .as("closes once")
        .isFalse();
    assertThat(repository.findWaiting()).extracting(ArmedTrade::id).doesNotContain(armed.id());
    repository.linkDecision(armed.id(), read.id());
  }

  @Test
  void theAisOwnPlanSurvivesTheRoundTrip() {
    Decision saved =
        decisions.save(
            new Decision(
                null,
                "XAUTUSD",
                Timeframe.M5,
                OPEN.plusSeconds(300),
                OPEN.plusSeconds(605),
                new BigDecimal("4005"),
                MarketRegime.RANGING,
                "test",
                null,
                null,
                DecisionOutcome.SKIPPED,
                SkipReason.LOW_CONVICTION,
                "Conviction 2",
                new SetupJudgement(
                    true,
                    Direction.SHORT,
                    SetupType.LIQUIDITY_SWEEP,
                    2,
                    "x",
                    "y",
                    List.of(),
                    null,
                    new AiTradePlan(4011, 3998, 3990, 3982)),
                null,
                null,
                null));

    assertThat(decisions.findById(saved.id()).orElseThrow().judgement().plan().target3())
        .isEqualTo(3982);
  }

  /** A stored own read that stayed out but left a ready trade. */
  private static Decision read(ReadyTrade idea, Instant open) {
    return new Decision(
        null,
        "XAUTUSD",
        Timeframe.M5,
        open,
        open.plusSeconds(305),
        new BigDecimal("4005"),
        MarketRegime.RANGING,
        "test",
        null,
        null,
        DecisionOutcome.SKIPPED,
        SkipReason.NO_SETUP,
        "Waiting for the break",
        new SetupJudgement(
            false,
            null,
            SetupType.NONE,
            1,
            "-",
            "Waiting for the break.",
            List.of(),
            null,
            null,
            List.of(idea)),
        null,
        null,
        null);
  }
}
