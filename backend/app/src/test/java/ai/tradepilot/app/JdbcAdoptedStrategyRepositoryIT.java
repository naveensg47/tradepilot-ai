package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V19 regime playbooks (ADR-0032). A playbook's parts are stored, read as
 * one set for the live pipeline, and retired together.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcAdoptedStrategyRepositoryIT {

  private static final Instant AT = Instant.parse("2026-12-10T09:00:00Z");

  @Autowired private AdoptedStrategyRepository repository;
  @Autowired private JdbcClient jdbc;

  @Test
  void aPlaybooksPartsAreReadTogetherAndRetiredTogether() {
    UUID user = user();
    repository.save(
        user, search(user), part("t1", "ETHUSD", PlaybookRegime.TRENDING, true), "pb1", AT);
    repository.save(
        user, search(user), part("r1", "ETHUSD", PlaybookRegime.RANGING, false), "pb1", AT);

    List<AdoptedStrategy> inForce = repository.newestInForce("ETHUSD", TradingStyle.INTRADAY);

    assertThat(inForce)
        .extracting(AdoptedStrategy::regime)
        .containsExactly(PlaybookRegime.TRENDING, PlaybookRegime.RANGING);
    assertThat(inForce).allSatisfy(a -> assertThat(a.playbookId()).isEqualTo("pb1"));
    assertThat(inForce.getFirst().withTrendOnly()).isTrue();

    assertThat(repository.retire(user, inForce.getLast().id(), AT.plusSeconds(60))).isTrue();
    assertThat(repository.newestInForce("ETHUSD", TradingStyle.INTRADAY)).isEmpty();
  }

  @Test
  void aSingleStrategyHasNoRegimeAndAPlaybookSlotIsUniquePerMarket() {
    UUID user = user();
    repository.save(user, search(user), part("s1", "SOLUSD", null, false), null, AT);

    List<AdoptedStrategy> inForce = repository.newestInForce("SOLUSD", TradingStyle.INTRADAY);
    assertThat(inForce).singleElement().satisfies(a -> assertThat(a.regime()).isNull());

    // One strategy per market kind: a second sideways part while one is in use is refused.
    repository.save(
        user, search(user), part("r1", "ADAUSD", PlaybookRegime.RANGING, false), "pb2", AT);
    assertThatThrownBy(() ->
            repository.save(
                user, search(user), part("r2", "ADAUSD", PlaybookRegime.RANGING, false), "pb3", AT))
        .isInstanceOf(DataIntegrityViolationException.class);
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

  /** A finished search row for the adoption to point at. */
  private long search(UUID user) {
    return jdbc.sql(
            "INSERT INTO strategy_search (user_id, status, request, started_at) VALUES (:user,"
                + " 'DONE', '{}'::jsonb, now()) RETURNING id")
        .param("user", user)
        .query(Long.class)
        .single();
  }

  /** A search result; with a regime it is a playbook part. */
  private static CandidateResult part(
      String id, String symbol, PlaybookRegime regime, boolean withTrendOnly) {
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
        regime,
        withTrendOnly,
        List.of(),
        null);
  }
}
