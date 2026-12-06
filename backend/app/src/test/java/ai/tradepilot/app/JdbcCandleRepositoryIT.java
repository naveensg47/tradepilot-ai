package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: boots the application against TimescaleDB, applies Flyway migrations and
 * exercises the candle repository. The scheduler and the live price feed are disabled so no
 * exchange calls are made.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    properties = {
      "tradepilot.marketdata.initial-delay=1h",
      "tradepilot.marketdata.live.enabled=false"
    })
@Import(PostgresTestContainer.class)
class JdbcCandleRepositoryIT {

  private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");

  @Autowired private CandleRepository repository;
  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  void migrationsCreateHypertableAndShedlockTable() {
    Integer hypertables =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM timescaledb_information.hypertables WHERE hypertable_name = 'candle'",
            Integer.class);
    Integer shedlock =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM information_schema.tables WHERE table_name = 'shedlock'",
            Integer.class);
    assertThat(hypertables).isEqualTo(1);
    assertThat(shedlock).isEqualTo(1);
  }

  @Test
  void upsertsAndReadsCandlesWithExactDecimals() {
    Candle first = candle(T0, "96200.5");
    Candle second = candle(T0.plusSeconds(3600), "96300.25");
    repository.upsertAll(List.of(second, first));
    // Re-ingesting the same key overwrites rather than duplicating.
    repository.upsertAll(List.of(candle(T0, "96201.0")));

    List<Candle> stored = repository.findRange("XAUTUSD", Timeframe.H1, T0, T0.plusSeconds(7200));

    assertThat(stored).extracting(Candle::openTime).containsExactly(T0, T0.plusSeconds(3600));
    assertThat(stored.getFirst().close()).isEqualByComparingTo("96201.0");
    assertThat(repository.findLatestOpenTime("XAUTUSD", Timeframe.H1))
        .contains(T0.plusSeconds(3600));
    assertThat(repository.findLatestOpenTime("XAUTUSD", Timeframe.M15)).isEmpty();
  }

  private static Candle candle(Instant openTime, String close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.H1,
        openTime,
        new BigDecimal("96000"),
        new BigDecimal("96500"),
        new BigDecimal("95900"),
        new BigDecimal(close),
        new BigDecimal("12.5"));
  }
}
