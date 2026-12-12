package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.feedback.CallFeedback;
import ai.tradepilot.signal.feedback.CallFeedbackRepository;
import ai.tradepilot.signal.feedback.Verdict;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V27 {@code call_feedback} and its repository (ADR-0046). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcCallFeedbackRepositoryIT {

  private static final Instant AT = Instant.parse("2031-04-05T10:00:00Z");

  @Autowired private CallFeedbackRepository repository;
  @Autowired private JdbcClient jdbc;

  @Test
  void keepsOneFeedbackPerReadAndListsItByWindow() {
    long read =
        jdbc.sql(
                "INSERT INTO analysis_run (symbol, timeframe, candle_open_time, decided_at,"
                    + " close_price, outcome, skip_reason) VALUES ('XAUTUSD', '15m', :at, :at,"
                    + " 3700, 'SKIPPED', 'NO_SETUP') RETURNING id")
            .param("at", AT.atOffset(java.time.ZoneOffset.UTC))
            .query(Long.class)
            .single();

    CallFeedback first = repository.save(read, Verdict.BAD, "Missed the sweep at 3690", AT);
    assertThat(first.symbol()).isEqualTo("XAUTUSD");
    assertThat(first.outcome()).isEqualTo("SKIPPED");
    assertThat(first.direction()).isNull();

    CallFeedback changed = repository.save(read, Verdict.GOOD, null, AT.plusSeconds(60));
    assertThat(changed.verdict()).isEqualTo(Verdict.GOOD);
    assertThat(changed.note()).isNull();
    assertThat(changed.createdAt()).isEqualTo(AT);

    assertThat(repository.changedBetween(AT, AT.plusSeconds(120), "XAUTUSD")).hasSize(1);
    assertThat(repository.changedBetween(AT, AT.plusSeconds(120), "BTCUSD")).isEmpty();
    assertThat(repository.delete(read)).isTrue();
    assertThat(repository.find(read)).isEmpty();
  }
}
