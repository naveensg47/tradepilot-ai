package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.signal.ask.ChartQuestion;
import ai.tradepilot.signal.ask.ChartQuestionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V70 {@code chart_question}, its repository, and the questions' tokens
 * counting in the daily AI budget after a restart (ADR-0125).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class ChartQuestionIT {

  private static final Instant AT = Instant.parse("2031-05-06T10:00:00Z");

  @Autowired private ChartQuestionRepository repository;
  @Autowired private AiSpendHistory spend;
  @Autowired private JdbcClient jdbc;

  @Test
  void storesQuestionsAndCountsTheirCost() {
    UUID me = user();
    repository.save(question(me, "first", AT, "It holds."));
    repository.save(question(me, "second", AT.plusSeconds(60), "It breaks."));
    repository.save(question(me, "cut off", AT.plusSeconds(90), null));
    repository.save(question(user(), "someone else", AT.plusSeconds(95), "x"));

    assertThat(repository.answered(me, "XAUTUSD", AT, 10))
        .extracting(ChartQuestion::question)
        .containsExactly("second", "first");
    assertThat(repository.answered(me, "XAUTUSD", AT, 1)).hasSize(1);
    assertThat(repository.answered(me, "BTCUSD", AT, 10)).isEmpty();
    assertThat(repository.answered(me, "XAUTUSD", AT, 10).getLast())
        .satisfies(q -> {
          assertThat(q.id()).isNotNull();
          assertThat(q.askedAt()).isEqualTo(AT);
          assertThat(q.price()).isNull();
          assertThat(q.costDollars()).isEqualByComparingTo("0.026");
        });

    ChartQuestionRepository.Spent spent = repository.spentSince(AT);
    assertThat(spent.questions()).isEqualTo(4);
    assertThat(spent.dollars()).isEqualByComparingTo("0.104");
    assertThat(spend.usedSince(AT).calls()).isEqualTo(4);
    assertThat(spend.usedSince(AT).inputTokens()).isEqualTo(20_000);
    assertThat(spend.usedSinceByModel(AT, "claude-opus").calls()).isEqualTo(4);
    assertThat(spend.usedSinceByModel(AT, "claude-fable").calls()).isZero();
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

  private static ChartQuestion question(UUID user, String text, Instant at, String answer) {
    return new ChartQuestion(
        null,
        user,
        "XAUTUSD",
        at,
        null,
        text,
        answer,
        null,
        "v1",
        "claude-opus-5-5",
        5000,
        300,
        new BigDecimal("0.026"));
  }
}
