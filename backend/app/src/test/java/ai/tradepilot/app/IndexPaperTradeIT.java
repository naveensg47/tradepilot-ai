package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.indexes.IndexOptionSettings;
import ai.tradepilot.indexes.OptionLeg;
import ai.tradepilot.indexes.PaperTrade;
import ai.tradepilot.indexes.PaperTrade.ExitReason;
import ai.tradepilot.indexes.PaperTradeRepository;
import ai.tradepilot.indexes.PaperType;
import ai.tradepilot.indexes.Side;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V87, the stored paper trade and the shipped contracts (ADR-0198). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class IndexPaperTradeIT {

  private static final Instant OPENED = Instant.parse("2027-01-04T05:00:20Z");

  @Autowired private PaperTradeRepository repository;
  @Autowired private IndexOptionSettings settings;
  @Autowired private JdbcClient jdbc;

  /** Leaves the table empty for other tests. */
  @AfterEach
  void cleanUp() {
    jdbc.sql("DELETE FROM index_paper_trade").update();
  }

  @Test
  void theConfiguredContractsAreTheOnesTraded() {
    assertThat(settings.vixShare()).isEqualTo(0.85);
    assertThat(settings.contracts())
        .containsExactly(
            new IndexOptionSettings.Contract("NIFTY50", DayOfWeek.TUESDAY, 50),
            new IndexOptionSettings.Contract("SENSEX", DayOfWeek.THURSDAY, 100));
  }

  @Test
  void keepsOneTradePerSignalAndItsResult() {
    PaperTrade stored = repository.add(trade(null, null)).orElseThrow();
    assertThat(repository.add(trade(null, null))).isEmpty();
    assertThat(repository.open()).containsExactly(trade(stored.id(), null));

    PaperTrade ended = trade(stored.id(), OPENED.plusSeconds(3600));
    repository.update(ended);
    assertThat(repository.open()).isEmpty();
    assertThat(repository.between(OPENED, OPENED.plusSeconds(1))).containsExactly(ended);
    assertThat(repository.between(OPENED.plusSeconds(1), OPENED.plusSeconds(2))).isEmpty();
  }

  /** A scalp, running or ended. */
  private static PaperTrade trade(Long id, Instant closed) {
    boolean open = closed == null;
    return new PaperTrade(
        id,
        "NIFTY50",
        PaperType.SCALP,
        Side.BUY,
        "A push.",
        OPENED.minusSeconds(20),
        OPENED,
        OPENED.plusSeconds(3600),
        65,
        new BigDecimal("25300.00"),
        new BigDecimal("25270.00"),
        new BigDecimal("25360.00"),
        List.of(
            new OptionLeg(
                Side.BUY,
                true,
                25300,
                LocalDate.of(2027, 1, 5),
                new BigDecimal("100.20"),
                new BigDecimal(open ? "99.80" : "120.55"))),
        new BigDecimal("6513.00"),
        open ? OPENED : closed,
        closed,
        open ? null : new BigDecimal("25340.00"),
        open ? null : ExitReason.TIME,
        new BigDecimal(open ? "-26.00" : "1322.75"),
        new BigDecimal("65.11"));
  }
}
