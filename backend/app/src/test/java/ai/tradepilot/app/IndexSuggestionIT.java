package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.indexes.IndexSettings;
import ai.tradepilot.indexes.IndexSuggestion;
import ai.tradepilot.indexes.IndexSuggestion.State;
import ai.tradepilot.indexes.IndexSuggestionRepository;
import ai.tradepilot.indexes.Side;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V86, the stored suggestion and the shipped numbers (ADR-0195). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class IndexSuggestionIT {

  private static final LocalDate DAY = LocalDate.of(2027, 1, 1);

  @Autowired private IndexSuggestionRepository repository;
  @Autowired private IndexSettings settings;
  @Autowired private JdbcClient jdbc;

  /** Leaves the table empty for other tests. */
  @AfterEach
  void cleanUp() {
    jdbc.sql("DELETE FROM index_suggestion").update();
  }

  @Test
  void theConfiguredRuleIsTheTestedOne() {
    assertThat(settings.lookbackDays()).isEqualTo(5);
    assertThat(settings.trendDays()).isEqualTo(50);
    assertThat(settings.rangeDays()).isEqualTo(14);
    assertThat(settings.stopRanges()).isEqualByComparingTo("1");
    assertThat(settings.targetShare()).isEqualByComparingTo("2");
    assertThat(settings.costPct()).isEqualByComparingTo("0.08");
    assertThat(settings.markets())
        .extracting(IndexSettings.Market::feedSymbol)
        .containsExactly("^NSEI", "^BSESN");
    assertThat(settings.markets())
        .extracting(IndexSettings.Market::lotSize)
        .containsExactly(65, 25);
    assertThat(settings.holidays())
        .filteredOn(d -> d.getYear() == 2027)
        .hasSize(10)
        .contains(LocalDate.of(2027, 1, 26));
    // Only the last quarter of 2026, which replayed days reach back into (ADR-0200).
    assertThat(settings.holidays())
        .filteredOn(d -> d.getYear() != 2027)
        .containsExactlyInAnyOrder(
            LocalDate.of(2026, 10, 2),
            LocalDate.of(2026, 10, 20),
            LocalDate.of(2026, 11, 10),
            LocalDate.of(2026, 11, 24),
            LocalDate.of(2026, 12, 25));
  }

  @Test
  void keepsOneSuggestionPerDayAndItsResult() {
    IndexSuggestion waiting = suggestion(null, State.WAITING, null, null);
    IndexSuggestion stored = repository.add(waiting).orElseThrow();
    assertThat(repository.add(waiting)).isEmpty();
    assertThat(repository.live("NIFTY50")).contains(stored);

    repository.update(suggestion(stored.id(), State.STOPPED, "25200", "24925"));
    assertThat(repository.live("NIFTY50")).isEmpty();
    assertThat(repository.all().getFirst().netPoints()).isEqualByComparingTo("-295");
  }

  /** A buy in a state. */
  private static IndexSuggestion suggestion(Long id, State state, String entry, String exit) {
    return new IndexSuggestion(
        id,
        "NIFTY50",
        DAY,
        Side.BUY,
        state,
        new BigDecimal("275.00"),
        new BigDecimal("550.00"),
        65,
        entry == null ? null : DAY.plusDays(3),
        entry == null ? null : new BigDecimal(entry),
        exit == null ? null : DAY.plusDays(4),
        exit == null ? null : new BigDecimal(exit),
        exit == null ? null : new BigDecimal("20"),
        Instant.parse("2027-01-01T10:20:00Z"));
  }
}
