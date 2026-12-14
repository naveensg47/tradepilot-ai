package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.risk.sleep.SleepModeRepository;
import ai.tradepilot.risk.sleep.SleepSettings;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V30 {@code sleep_mode} and its repository (ADR-0052). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcSleepModeRepositoryIT {

  private static final Instant AT = Instant.parse("2031-05-01T10:00:00Z");
  private static final Instant LATE = Instant.parse("2031-05-02T01:30:00Z");

  @Autowired private SleepModeRepository repository;
  @Autowired private JdbcClient jdbc;

  @Test
  void savesTheSetUpAndNeverShortensTheSleepInProgress() {
    UUID user = user();
    assertThat(repository.find(user)).isEmpty();

    repository.save(
        user, new SleepSettings(true, LocalTime.of(23, 30), LocalTime.of(7, 0), null, null), AT);
    repository.commit(user, LATE, AT);
    repository.commit(user, LATE.minusSeconds(3600), AT);
    repository.save(
        user, new SleepSettings(false, LocalTime.of(22, 0), LocalTime.of(6, 0), null, null), AT);

    SleepSettings stored = repository.find(user).orElseThrow();
    assertThat(stored.scheduleEnabled()).isFalse();
    assertThat(stored.start()).isEqualTo(LocalTime.of(22, 0));
    assertThat(stored.committedUntil()).isEqualTo(LATE);
  }

  /** A user row, because sleep_mode references app_user. */
  private UUID user() {
    UUID user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@example.com")
        .update();
    return user;
  }
}
