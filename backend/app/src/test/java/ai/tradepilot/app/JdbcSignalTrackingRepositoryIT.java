package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.tracker.PaperTradeRules;
import ai.tradepilot.tracker.PriceSource;
import ai.tradepilot.tracker.SignalEventType;
import ai.tradepilot.tracker.SignalTrackingRepository;
import ai.tradepilot.tracker.TrackedSignal;
import ai.tradepilot.tracker.TrackerSettings;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V6 tracking columns and {@code signal_event} with the tracker's JDBC
 * repository, against a real database.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcSignalTrackingRepositoryIT {

  private static final Instant OPEN = Instant.parse("2026-12-06T03:00:00Z");

  @Autowired private DecisionRepository decisions;
  @Autowired private SignalTrackingRepository tracking;

  @Test
  void loadsOpenSignalsAndStoresEachStep() {
    Decision stored = decisions.save(signal());
    TrackedSignal open =
        tracking.findOpen().stream()
            .filter(s -> s.decisionId() == stored.id())
            .findFirst()
            .orElseThrow();
    assertThat(open.tracking().status()).isEqualTo(SignalStatus.NEW);
    assertThat(open.candleOpenTime()).isEqualTo(OPEN);

    Instant fill = OPEN.plusSeconds(3600 + 60);
    var activated =
        PaperTradeRules.onPrice(
            open, new BigDecimal("96000"), fill, PriceSource.LIVE, TrackerSettings.defaults());
    tracking.save(activated);
    var stopped =
        PaperTradeRules.onPrice(
            activated.signal(),
            new BigDecimal("95300"),
            fill.plusSeconds(60),
            PriceSource.LIVE,
            TrackerSettings.defaults());
    tracking.save(stopped);

    SignalTracking t = decisions.findById(stored.id()).orElseThrow().signal().tracking();
    assertThat(t.status()).isEqualTo(SignalStatus.STOPPED);
    assertThat(t.resultR()).isEqualByComparingTo("-1");
    assertThat(t.closedAt()).isNotNull();
    assertThat(tracking.findEvents(stored.id()))
        .extracting(e -> e.type())
        .containsExactly(SignalEventType.ACTIVATED, SignalEventType.STOPPED);
    assertThat(tracking.findOpen()).noneMatch(s -> s.decisionId() == stored.id());
  }

  /** A long signal: entry 96000, stop 95400, targets 96600/97200/97800. */
  private static Decision signal() {
    TradeSignal plan =
        new TradeSignal(
            Direction.LONG,
            SetupType.BREAKOUT,
            4,
            new TradeLevels(
                bd("96000"),
                bd("95400"),
                bd("96600"),
                bd("97200"),
                bd("97800"),
                bd("600"),
                bd("3.0"),
                null),
            new PositionSize(83, bd("49.80"), bd("7968.00"), bd("0.80"), false),
            bd("10000"),
            SignalTracking.created(),
            null);
    return new Decision(
        null,
        "BTCUSD",
        Timeframe.H1,
        OPEN,
        OPEN.plusSeconds(3605),
        bd("96010"),
        null,
        null,
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        null,
        null,
        null,
        plan);
  }

  /** Short for {@code new BigDecimal(text)}. */
  private static BigDecimal bd(String text) {
    return new BigDecimal(text);
  }
}
