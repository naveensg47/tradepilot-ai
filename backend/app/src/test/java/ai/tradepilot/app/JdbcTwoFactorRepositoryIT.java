package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.user.auth.TwoFactorRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V31 {@code user_two_factor} / {@code user_recovery_code} and their
 * repository (ADR-0054). The conditional updates are what stop a code or recovery code from being
 * used twice, so they are checked against real PostgreSQL.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcTwoFactorRepositoryIT {

  private static final Instant AT = Instant.parse("2031-05-01T10:00:00Z");

  @Autowired private TwoFactorRepository repository;
  @Autowired private JdbcClient jdbc;

  @Test
  void setupEnableReplayAndRecoveryCodes() {
    UUID user = user();
    assertThat(repository.find(user)).isEmpty();

    assertThat(repository.savePending(user, "v1:first", AT)).isTrue();
    assertThat(repository.savePending(user, "v1:second", AT)).isTrue();
    assertThat(repository.find(user).orElseThrow().enabled()).isFalse();

    assertThat(repository.enable(user, 100, List.of("a".repeat(64), "b".repeat(64)), AT)).isTrue();
    assertThat(repository.enable(user, 101, List.of(), AT)).isFalse();
    assertThat(repository.savePending(user, "v1:third", AT)).isFalse();
    assertThat(repository.find(user).orElseThrow().secretCipher()).isEqualTo("v1:second");

    assertThat(repository.markStepUsed(user, 100)).isFalse();
    assertThat(repository.markStepUsed(user, 101)).isTrue();
    assertThat(repository.markStepUsed(user, 101)).isFalse();

    assertThat(repository.useRecoveryCode(user, "a".repeat(64), AT)).isTrue();
    assertThat(repository.useRecoveryCode(user, "a".repeat(64), AT)).isFalse();
    assertThat(repository.recoveryCodesLeft(user)).isEqualTo(1);

    repository.delete(user);
    assertThat(repository.find(user)).isEmpty();
    assertThat(repository.recoveryCodesLeft(user)).isZero();
  }

  /** A user row, because the tables reference app_user. */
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
