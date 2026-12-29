package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.backtest.aitest.AiTest;
import ai.tradepilot.backtest.aitest.AiTestQuestion;
import ai.tradepilot.backtest.aitest.AiTestRepository;
import ai.tradepilot.backtest.aitest.AiTestRequest;
import ai.tradepilot.backtest.aitest.AiTestService;
import ai.tradepilot.backtest.aitest.AiTestStatus;
import ai.tradepilot.backtest.aitest.PastSignal;
import ai.tradepilot.backtest.aitest.ReadScore;
import ai.tradepilot.backtest.aitest.SignalScore;
import ai.tradepilot.backtest.aitest.TradeScore;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V74, the stored tests of the AI on past markets, and their cost counting
 * in the daily AI budget (ADR-0137).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcAiTestRepositoryIT {

  private static final Instant AT = Instant.parse("2031-06-07T10:00:00Z");
  private static final String MODEL = "claude-it";

  @Autowired private AiTestRepository tests;
  @Autowired private AiTestService service;
  @Autowired private AiSpendHistory spend;
  @Autowired private JdbcClient jdbc;

  @Test
  void keepsATestFromStartToEndAndCountsItsCost() {
    UUID me = user();
    AiTestRequest request = new AiTestRequest(List.of("XAUTUSD"), 50, List.of("a", "b"));
    long id = create(me, request);
    assertThatThrownBy(() -> create(me, request)).isInstanceOf(DuplicateKeyException.class);
    tests.note(id, "Loading");
    assertThat(tests.active().orElseThrow().note()).isEqualTo("Loading");

    Instant first = Instant.parse("2026-08-03T10:00:00Z");
    tests.begin(id, List.of(question(first, "a"), question(first, "b"), question(AT, "a")));
    List<AiTestQuestion> waiting = tests.waiting(id);
    assertThat(waiting).extracting(AiTestQuestion::version).containsExactly("a", "b", "a");
    assertThat(tests.usedMoments("XAUTUSD", MODEL)).containsExactlyInAnyOrder(first, AT);

    // A group counts at the most it can cost before it is sent.
    long group = tests.openGroup(id, waiting, new BigDecimal("1.50"), AT);
    assertThat(spend.pastTestDollarsSince(AT)).isEqualByComparingTo("1.50");
    assertThat(spend.usedSince(AT).calls()).isZero();
    tests.sent(group, "msgbatch_1");
    assertThat(tests.openGroups()).anyMatch(g -> "msgbatch_1".equals(g.providerId()));

    ReadScore score =
        new ReadScore(
            62,
            0.4,
            List.of(
                new TradeScore(Direction.LONG, true, AT, 100, 90, 110, "TARGET", 0.9, 0.1, 0.48)),
            1,
            2);
    tests.answered(
        waiting.get(0).id(),
        new SetupJudgement(false, null, SetupType.NONE, 1, "", "quiet", List.of(), null),
        score);
    tests.failed(waiting.get(1).id(), "cut off");
    tests.closeGroup(group, new BigDecimal("0.09"), AT.plusSeconds(60));

    assertThat(spend.pastTestDollarsSince(AT)).isEqualByComparingTo("0.09");
    assertThat(spend.pastTestDollarsSince(AT.plusSeconds(1))).isZero();
    assertThat(tests.waiting(id)).as("the unanswered one waits again").hasSize(1);
    assertThat(tests.scored(me, MODEL))
        .singleElement()
        .satisfies(s -> {
          assertThat(s.version()).isEqualTo("a");
          assertThat(s.score()).isEqualTo(score);
        });
    assertThat(tests.scored(user(), MODEL)).isEmpty();
    // Only the first moment has an answer, and "c" was not asked about it yet.
    assertThat(tests.newTo(me, "XAUTUSD", MODEL, List.of("c"))).containsExactly(first);
    assertThat(tests.newTo(me, "XAUTUSD", MODEL, List.of("c", "b"))).isEmpty();
    assertThat(tests.newTo(user(), "XAUTUSD", MODEL, List.of("c"))).isEmpty();
    assertThat(tests.averageCost(MODEL, 3).orElseThrow()).isEqualByComparingTo("0.03");
    assertThat(tests.averageCost(MODEL, 4)).isEmpty();
    assertThat(tests.unsentGroups(id)).isZero();

    assertThat(tests.finish(id, AiTestStatus.STOPPED, "Stopped by you.", AT)).isTrue();
    assertThat(tests.finish(id, AiTestStatus.DONE, null, AT)).isFalse();
    AiTest ended = tests.recent(me, 5).getFirst();
    assertThat(ended.status()).isEqualTo(AiTestStatus.STOPPED);
    assertThat(ended.request()).isEqualTo(request);
    assertThat(ended.questions()).as("questions never sent are dropped").isEqualTo(2);
    assertThat(ended.answered()).isEqualTo(1);
    assertThat(ended.failed()).isEqualTo(1);
    assertThat(ended.spentUsd()).isEqualByComparingTo("0.09");
  }

  @Test
  void keepsSignalsApartFromTheAisOwnReads() {
    UUID me = user();
    String model = "claude-signals";
    AiTestRequest request = new AiTestRequest(List.of("BTCUSD"), 50, List.of("s"), true);
    long id = tests.create(me, request, model, BigDecimal.ONE, BigDecimal.TWO, AT);
    assertThat(tests.active().orElseThrow().request()).isEqualTo(request);
    PastSignal signal =
        new PastSignal(
            new AdoptedStrategy(
                5,
                "BTCUSD",
                TradingStyle.SWING,
                SetupFamily.EMA_CROSS,
                Timeframe.H1,
                Map.of("fast", 9, "slow", 21),
                new BigDecimal("400"),
                new BigDecimal("900"),
                BigDecimal.ZERO,
                48,
                "abc",
                AT),
            Direction.SHORT,
            -1.05);
    tests.begin(id, List.of(new AiTestQuestion(0, id, "BTCUSD", AT, "s", signal)));
    AiTestQuestion stored = tests.waiting(id).getFirst();
    assertThat(stored.signal()).isEqualTo(signal);

    SignalScore score = new SignalScore(true, -1.05);
    tests.signalAnswered(
        stored.id(),
        new SetupJudgement(false, null, SetupType.NONE, 1, "", "quiet", List.of(), null),
        score);

    assertThat(tests.signalScores(me, model, "s")).containsExactly(score);
    assertThat(tests.usedSignals("BTCUSD", model)).containsExactly(AT);
    assertThat(tests.usedMoments("BTCUSD", model)).isEmpty();
    assertThat(tests.scored(me, model)).isEmpty();
    assertThat(tests.newTo(me, "BTCUSD", model, List.of("x"))).isEmpty();
    tests.finish(id, AiTestStatus.DONE, null, AT);
  }

  @Test
  void theAppKnowsWhenItsModelsTrainingEnded() {
    assertThat(service.options().cleanFrom()).isEqualTo(LocalDate.of(2026, 7, 1));
    assertThat(service.options().versions()).hasSize(3);
    assertThat(service.options().unavailable()).contains("no key");
  }

  private long create(UUID me, AiTestRequest request) {
    return tests.create(me, request, MODEL, new BigDecimal("4"), new BigDecimal("8"), AT);
  }

  private static AiTestQuestion question(Instant at, String version) {
    return new AiTestQuestion(0, 0, "XAUTUSD", at, version);
  }

  /** A stored account. */
  private UUID user() {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO app_user (id, email, password_hash, role, status, created_at)
            VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())
            """)
        .param("id", id)
        .param("email", id + "@example.test")
        .update();
    return id;
  }
}
