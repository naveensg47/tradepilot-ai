package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.pipeline.WeekendPauseRepository;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V28 {@code weekend_pause} and its repository (ADR-0048). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcWeekendPauseRepositoryIT {

  @Autowired private WeekendPauseRepository repository;

  @Test
  void keepsOneSwitch() {
    repository.save(false, Instant.parse("2031-05-01T10:00:00Z"));
    assertThat(repository.find()).contains(false);
    repository.save(true, Instant.parse("2031-05-01T11:00:00Z"));
    assertThat(repository.find()).contains(true);
  }
}
