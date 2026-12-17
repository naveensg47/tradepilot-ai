package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.backtest.research.adopt.AdoptionActor;
import ai.tradepilot.backtest.research.adopt.AdoptionRecord;
import ai.tradepilot.backtest.research.adopt.AdoptionRecordRepository;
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
 * R14 against real PostgreSQL (Flyway V45): adoption record lines are stored and read back per
 * account, newest first, and the database refuses to change or delete one.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class AdoptionRecordIT {

  private static final Instant AT = Instant.parse("2026-12-17T06:30:00Z");

  @Autowired private AdoptionRecordRepository records;
  @Autowired private JdbcClient jdbc;

  @Test
  void linesAreKeptPerAccountNewestFirstAndCannotBeChangedOrDeleted() {
    UUID user = user();
    UUID other = user();
    long adoption = adoption(user);
    records.append(user, line(adoption, "ADOPTED", AdoptionActor.TRADER, AT));
    AdoptionRecord retired =
        records.append(
            user, line(adoption, "RETIRED", AdoptionActor.HEALTH_CHECK, AT.plusSeconds(60)));

    List<AdoptionRecord> mine = records.newest(user, 10);
    assertThat(mine).extracting(AdoptionRecord::action).containsExactly("RETIRED", "ADOPTED");
    assertThat(mine.getFirst().actor()).isEqualTo(AdoptionActor.HEALTH_CHECK);
    assertThat(mine.getLast().rulesVersion()).isEqualTo("research-v2");
    assertThat(records.newest(other, 10)).isEmpty();
    // Who adopted it reads the ADOPTED line, not the later RETIRED one, and only this account's.
    assertThat(records.adoptedBy(user, adoption)).contains(AdoptionActor.TRADER);
    assertThat(records.adoptedBy(other, adoption)).isEmpty();

    assertThatThrownBy(() ->
            jdbc.sql("UPDATE strategy_adoption_record SET reason = 'edited' WHERE id = :id")
                .param("id", retired.id())
                .update())
        .hasMessageContaining("append-only");
    assertThatThrownBy(() ->
            jdbc.sql("DELETE FROM strategy_adoption_record WHERE id = :id")
                .param("id", retired.id())
                .update())
        .hasMessageContaining("append-only");
    assertThat(records.newest(user, 10)).hasSize(2);
  }

  private AdoptionRecord line(long adoption, String action, AdoptionActor actor, Instant at) {
    return new AdoptionRecord(
        null,
        action,
        actor,
        adoption,
        "BTCUSD",
        "INTRADAY",
        null,
        "c1",
        null,
        "research-v2",
        "test",
        at);
  }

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

  /** A retired adoption row for the record to point at (retired, so nothing trades it). */
  private long adoption(UUID user) {
    return jdbc.sql(
            "INSERT INTO adopted_strategy (user_id, symbol, style, candidate_id, strategy,"
                + " adopted_at, retired_at) VALUES (:user, 'BTCUSD', 'INTRADAY', 'c1', '{}'::jsonb,"
                + " now(), now()) RETURNING id")
        .param("user", user)
        .query(Long.class)
        .single();
  }
}
