package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.health.HealthAction;
import ai.tradepilot.backtest.research.health.HealthReport;
import ai.tradepilot.backtest.research.health.HealthStatus;
import ai.tradepilot.backtest.research.health.StrategyHealth;
import ai.tradepilot.backtest.research.health.StrategyHealthRepository;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.RobustnessReport;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V36 strategy health (ADR-0067). Checks are stored with their report, the
 * newest check per adoption in use is read back, retired adoptions drop out, and only checks that
 * did something are listed as actions.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcStrategyHealthRepositoryIT {

  private static final Instant AT = Instant.parse("2026-12-15T01:30:00Z");

  @Autowired private AdoptedStrategyRepository adopted;
  @Autowired private StrategyHealthRepository checks;
  @Autowired private JdbcClient jdbc;

  @Test
  void storesChecksAndReadsTheNewestPerAdoptionInUse() {
    UUID user = user();
    long search = search(user);
    AdoptedStrategy a = adopted.save(user, search, candidate("c1", "LTCUSD"), null, AT);

    checks.save(user, check(a.id(), AT, HealthStatus.HEALTHY, HealthAction.NONE));
    checks.save(
        user, check(a.id(), AT.plusSeconds(86_400), HealthStatus.WEAKENING, HealthAction.NONE));

    List<StrategyHealth> latest = checks.latestOfActive(user);
    assertThat(latest)
        .singleElement()
        .satisfies(h -> {
          assertThat(h.status()).isEqualTo(HealthStatus.WEAKENING);
          assertThat(h.report().last90().trades()).isEqualTo(12);
          assertThat(h.report().reason()).isEqualTo("Weakening: numbers.");
        });
    assertThat(checks.recentActions(user, 10)).isEmpty();
    assertThat(adopted.usersWithActive()).contains(user);
    assertThat(adopted.justification(user, a.id()))
        .get()
        .satisfies(c -> assertThat(c.robustness().worstLikelyDrawdownR()).isEqualTo(6.5));

    checks.save(
        user, check(a.id(), AT.plusSeconds(2 * 86_400), HealthStatus.BROKEN, HealthAction.RETIRED));
    adopted.retire(user, a.id(), AT.plusSeconds(2 * 86_400));

    assertThat(checks.latestOfActive(user)).isEmpty();
    assertThat(checks.recentActions(user, 10))
        .singleElement()
        .satisfies(h -> assertThat(h.action()).isEqualTo(HealthAction.RETIRED));
  }

  private static StrategyHealth check(
      long adoptionId, Instant at, HealthStatus status, HealthAction action) {
    SliceStats s = new SliceStats(12, 5, 41.7, -1.2, -0.1, 0.8, 3, 3, -1, 3);
    return new StrategyHealth(
        0,
        adoptionId,
        "LTCUSD",
        TradingStyle.INTRADAY,
        at,
        status,
        action,
        new HealthReport(
            "EMA_CROSS",
            s,
            s,
            0.3,
            6.5,
            status == HealthStatus.WEAKENING ? "Weakening: numbers." : "Other.",
            null),
        null,
        null);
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

  private long search(UUID user) {
    return jdbc.sql(
            "INSERT INTO strategy_search (user_id, status, request, started_at) VALUES (:user,"
                + " 'DONE', '{}'::jsonb, now()) RETURNING id")
        .param("user", user)
        .query(Long.class)
        .single();
  }

  private static CandidateResult candidate(String id, String symbol) {
    SliceStats stats = new SliceStats(20, 10, 50, 4, 0.2, 1.4, 2, 3, 2, 1);
    return new CandidateResult(
        id,
        symbol,
        TradingStyle.INTRADAY,
        SetupFamily.EMA_CROSS,
        Map.of("fast", 9, "slow", 21),
        "15m",
        300,
        600,
        0,
        24,
        stats,
        stats,
        stats,
        3,
        4,
        Verdict.HELD_UP,
        List.of(),
        null,
        false,
        List.of(),
        new RobustnessReport(2, 3, 0.1, 1.5, 0.12, 85, 0.02, 6.5, 0.1, null, List.of()));
  }
}
