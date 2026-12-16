package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.signal.review.DailyReview;
import ai.tradepilot.signal.review.DailyReviewRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V26 {@code daily_review}, its repository, and the review's AI tokens
 * counting in the daily AI budget after a restart (ADR-0043).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcDailyReviewRepositoryIT {

  private static final Instant AT = Instant.parse("2031-03-04T01:00:00Z");

  @Autowired private DailyReviewRepository repository;
  @Autowired private AiSpendHistory spend;
  @Autowired private org.springframework.jdbc.core.simple.JdbcClient jdbc;

  @Test
  void storesOneReviewPerDayAndCountsItsTokens() {
    LocalDate day = LocalDate.of(2031, 3, 3);
    long callsBefore = spend.usedSince(AT.minusSeconds(60)).calls();

    DailyReview saved = repository.save(review(day, List.of("Lesson one", "Lesson two"), 500));
    assertThat(saved.id()).isNotNull();
    assertThat(saved.lessons()).containsExactly("Lesson one", "Lesson two");
    assertThat(saved.netPoints()).isEqualByComparingTo("4.5");

    jdbc.sql("UPDATE daily_review SET shared_safe = FALSE WHERE id = :id")
        .param("id", saved.id())
        .update();
    assertThat(repository.find(day)).isEmpty();
    assertThat(repository.latest().filter(r -> day.equals(r.reviewDate()))).isEmpty();
    assertThat(spend.usedSince(AT.minusSeconds(60)).calls()).isEqualTo(callsBefore + 1);

    DailyReview again = repository.save(review(day, List.of("Rewritten"), 0));
    assertThat(again.id()).isEqualTo(saved.id());
    assertThat(again.lessons()).containsExactly("Rewritten");
    assertThat(again.aiInputTokens()).as("tokens add up over reruns").isEqualTo(500);
    assertThat(repository.latest()).get().extracting(DailyReview::reviewDate).isEqualTo(day);
    assertThat(spend.usedSince(AT.minusSeconds(60)).calls()).isEqualTo(callsBefore + 1);
  }

  private static DailyReview review(LocalDate day, List<String> lessons, long tokens) {
    return new DailyReview(
        null,
        day,
        "Asia/Kolkata",
        AT.minusSeconds(86_400),
        AT,
        2,
        1,
        1,
        new BigDecimal("4.5"),
        "A mixed day.",
        lessons,
        true,
        "Yesterday: 2 calls",
        "facts",
        "claude-opus-5-5",
        tokens,
        tokens / 10,
        AT);
  }
}
