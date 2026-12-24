package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.tracker.slow.SlowTrade;
import ai.tradepilot.tracker.slow.SlowTradeCheckpoint;
import ai.tradepilot.tracker.slow.SlowTradeRepository;
import ai.tradepilot.tracker.slow.SlowTradeSettings;
import ai.tradepilot.tracker.slow.SlowTradeStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V71, the slow practice trades' storage and their configuration. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class SlowTradesIT {

  private static final String SYMBOL = "SLOWUSD";
  private static final Instant AT = Instant.parse("2026-12-18T20:00:00Z");

  @Autowired private SlowTradeRepository repository;
  @Autowired private SlowTradeSettings settings;
  @Autowired private JdbcClient jdbc;

  /** Leaves the database as other tests expect it. */
  @AfterEach
  void cleanUp() {
    jdbc.sql("DELETE FROM slow_trade WHERE symbol = 'SLOWUSD'").update();
    jdbc.sql("DELETE FROM slow_trade_checkpoint WHERE symbol = 'SLOWUSD'").update();
    jdbc.sql("DELETE FROM slow_trade_switch").update();
  }

  @Test
  void theConfiguredRuleIsTheTestedOne() {
    assertThat(settings.lookbackHours()).isEqualTo(120);
    assertThat(settings.rangeDays()).isEqualTo(14);
    assertThat(settings.stopRanges()).isEqualByComparingTo("3");
    assertThat(settings.targetShare()).isEqualByComparingTo("0.5");
    assertThat(settings.costPct("BTCUSD")).isEqualByComparingTo("0.14");
    assertThat(settings.costPct("XAUTUSD")).isEqualByComparingTo("0.03");
    assertThat(settings.fundingPctPer8h()).isEqualByComparingTo("0.01");
  }

  @Test
  void storesATradeAndItsResult() {
    SlowTrade open = repository.save(trade(AT));
    assertThat(repository.findNewest(SYMBOL)).contains(open);
    assertThatThrownBy(() -> repository.save(trade(AT.plusSeconds(3600))))
        .isInstanceOf(DuplicateKeyException.class);

    SlowTrade closed =
        new SlowTrade(
            open.id(),
            SYMBOL,
            open.direction(),
            open.openedAt(),
            open.entry(),
            open.stop(),
            open.target(),
            open.dayRange(),
            SlowTradeStatus.TARGET,
            AT.plus(Duration.ofDays(5)),
            open.target(),
            new BigDecimal("0.3"),
            new BigDecimal("0.49"));
    assertThat(repository.save(closed)).isEqualTo(closed);

    SlowTrade next = repository.save(trade(AT.plus(Duration.ofDays(6))));
    assertThat(repository.findNewest(SYMBOL)).contains(next);
    assertThat(repository.findAll()).startsWith(next, closed);
  }

  @Test
  void keepsTheNewestCheckpointAndTheSwitch() {
    repository.saveCheckpoint(new SlowTradeCheckpoint(SYMBOL, AT, BigDecimal.ONE));
    SlowTradeCheckpoint newest =
        new SlowTradeCheckpoint(SYMBOL, AT.plusSeconds(3600), BigDecimal.TEN);
    repository.saveCheckpoint(newest);
    assertThat(repository.findCheckpoints())
        .filteredOn(c -> c.symbol().equals(SYMBOL))
        .containsExactly(newest);

    assertThat(repository.findEnabled()).isEmpty();
    repository.saveEnabled(true, AT);
    repository.saveEnabled(false, AT);
    assertThat(repository.findEnabled()).contains(false);
  }

  /** An open sell. */
  private static SlowTrade trade(Instant openedAt) {
    return new SlowTrade(
        null,
        SYMBOL,
        Direction.SHORT,
        openedAt,
        new BigDecimal("100"),
        new BigDecimal("130"),
        new BigDecimal("85"),
        new BigDecimal("10"),
        SlowTradeStatus.OPEN,
        null,
        null,
        null,
        null);
  }
}
