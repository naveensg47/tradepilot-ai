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

  private static final TrackerSettings SETTINGS = TrackerSettings.defaults();

  @Autowired private DecisionRepository decisions;
  @Autowired private SignalTrackingRepository tracking;
  @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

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

  /** ADR-0170: a wrong result is replaced once and the first one kept. */
  @Test
  @org.springframework.transaction.annotation.Transactional
  void aCorrectedResultReplacesTheStepsAndKeepsTheFirstOnes() {
    long id =
        decisions.save(signal(ai.tradepilot.common.domain.TradingStyle.SWING, Timeframe.H1)).id();
    jdbc.update(
        "INSERT INTO signal_recheck (signal_id) SELECT id FROM signal WHERE analysis_run_id = ?",
        id);
    assertThat(tracking.findToRecheck(100)).noneMatch(r -> r.fresh().decisionId() == id);
    TrackedSignal open =
        tracking.findOpen().stream().filter(s -> s.decisionId() == id).findFirst().orElseThrow();
    Instant fill = open.signalTime().plusSeconds(60);
    tracking.save(PaperTradeRules.onPrice(open, bd("96000"), fill, PriceSource.LIVE, SETTINGS));
    TrackedSignal active =
        tracking.findOpen().stream().filter(s -> s.decisionId() == id).findFirst().orElseThrow();
    tracking.save(
        PaperTradeRules.onPrice(
            active, bd("97800"), fill.plusSeconds(60), PriceSource.LIVE, SETTINGS));

    var recheck =
        tracking.findToRecheck(100).stream()
            .filter(r -> r.fresh().decisionId() == id)
            .findFirst()
            .orElseThrow();
    assertThat(recheck.stored().status()).isEqualTo(SignalStatus.TARGET_HIT);
    assertThat(recheck.fresh().tracking()).isEqualTo(SignalTracking.created());
    var right =
        PaperTradeRules.onPrice(
            recheck.fresh(), bd("95000"), fill, PriceSource.CANDLE_REPLAY, SETTINGS);
    tracking.correct(right, fill.plusSeconds(600));

    SignalTracking now = decisions.findById(id).orElseThrow().signal().tracking();
    assertThat(now.status()).isEqualTo(SignalStatus.STOPPED);
    assertThat(now.resultR()).isEqualByComparingTo("-1");
    assertThat(tracking.findEvents(id))
        .extracting(e -> e.type())
        .containsExactly(SignalEventType.ACTIVATED, SignalEventType.STOPPED);
    assertThat(
            jdbc.queryForObject(
                "SELECT first_result ->> 'status' || jsonb_array_length(first_result -> 'events')"
                    + " FROM signal_recheck c JOIN signal s ON s.id = c.signal_id"
                    + " WHERE s.analysis_run_id = ?",
                String.class,
                id))
        .isEqualTo("TARGET_HIT4");
    assertThat(tracking.findToRecheck(100)).noneMatch(r -> r.fresh().decisionId() == id);
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void typedEntriesKeepTheirReadClockAndUseTheStoredHoldClockAfterRestart() {
    for (var style : ai.tradepilot.common.domain.TradingStyle.values()) {
      var frame =
          switch (style) {
            case SCALP -> Timeframe.M5;
            case INTRADAY -> Timeframe.M15;
            case SWING -> Timeframe.H1;
          };
      var stored = decisions.save(signal(style, frame));
      var settings = new TrackerSettings(1, 12);
      var fresh = TrackedSignal.of(stored);
      var reloaded =
          tracking.findOpen().stream()
              .filter(s -> s.decisionId() == stored.id())
              .findFirst()
              .orElseThrow();
      for (var s : java.util.List.of(fresh, reloaded)) {
        assertThat(s.entryDeadline(settings)).isEqualTo(stored.candleOpenTime().plusSeconds(600));
        var active =
            PaperTradeRules.onPrice(
                    s, bd("96000"), s.signalTime().plusSeconds(60), PriceSource.LIVE, settings)
                .signal();
        assertThat(active.timeStop(settings))
            .isEqualTo(s.signalTime().plus(frame.duration().multipliedBy(12)));
        var after =
            PaperTradeRules.onPrice(
                    active,
                    bd("96001"),
                    s.signalTime().plusSeconds(3601),
                    PriceSource.LIVE,
                    settings)
                .signal();
        assertThat(after.tracking().status())
            .isEqualTo(frame == Timeframe.M5 ? SignalStatus.TIMED_OUT : SignalStatus.ACTIVE);
      }
    }
  }

  /** A long signal: entry 96000, stop 95400, targets 96600/97200/97800. */
  private static Decision signal() {
    return signal(null, null);
  }

  private static Decision signal(ai.tradepilot.common.domain.TradingStyle style, Timeframe frame) {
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
    if (style != null)
      plan =
          plan.withHorizon(new ai.tradepilot.signal.decision.TradeHorizon(style, frame, bd("15")));
    Instant at = style == null ? OPEN : OPEN.plusSeconds((style.ordinal() + 1) * 300L);
    return new Decision(
        null,
        "BTCUSD",
        style == null ? Timeframe.H1 : Timeframe.M5,
        at,
        at.plusSeconds(style == null ? 3605 : 305),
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
