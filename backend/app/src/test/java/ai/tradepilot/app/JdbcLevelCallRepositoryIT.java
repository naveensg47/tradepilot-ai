package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.levels.LevelBehaviour;
import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.levelcalls.LevelCallRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: level calls read back out of the stored verdict JSON (ADR-0122). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcLevelCallRepositoryIT {

  private static final Instant OPEN = Instant.parse("2026-12-05T03:00:00Z");
  private static final String SYMBOL = "LEVELTEST";

  @Autowired private DecisionRepository decisions;
  @Autowired private LevelCallRepository calls;

  @Test
  void readsTheCallsOldestFirstAndSkipsReadsWithoutAny() {
    LevelCall fake = new LevelCall(3640, LevelBehaviour.FAKE_BREAK, 3622, "Weak volume.");
    LevelCall holds = new LevelCall(3622, LevelBehaviour.TURN_BACK, 3635, "Held twice.");
    long second = save(OPEN.plusSeconds(900), judged(List.of(holds)));
    long first = save(OPEN, judged(List.of(fake, holds)));
    save(OPEN.plusSeconds(1800), judged(List.of()));
    save(OPEN.plusSeconds(2700), null);

    var found = calls.findSince(SYMBOL, OPEN);

    assertThat(found).extracting(c -> c.decisionId()).containsExactly(first, first, second);
    assertThat(found).extracting(c -> c.call()).containsExactly(fake, holds, holds);
    assertThat(calls.findSince(SYMBOL, OPEN.plusSeconds(3600))).isEmpty();
    assertThat(decisions.findById(first).orElseThrow().judgement().levelCalls())
        .containsExactly(fake, holds);
  }

  /** Stores a skipped read with this verdict and returns its id. */
  private long save(Instant open, SetupJudgement judgement) {
    return decisions
        .save(
            new Decision(
                null,
                SYMBOL,
                Timeframe.M15,
                open,
                open.plusSeconds(905),
                new BigDecimal("3630"),
                null,
                null,
                null,
                null,
                DecisionOutcome.SKIPPED,
                SkipReason.NO_SETUP,
                null,
                judgement,
                null,
                null,
                null))
        .id();
  }

  /** A no-trade verdict with these level calls. */
  private static SetupJudgement judged(List<LevelCall> levels) {
    return new SetupJudgement(
        false,
        null,
        SetupType.NONE,
        1,
        "x",
        "Between two levels.",
        List.of(),
        null,
        null,
        List.of(),
        List.of(),
        levels);
  }
}
