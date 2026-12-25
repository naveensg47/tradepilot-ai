package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.secondlook.SecondLookVerdict;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.notification.feed.AlertFeed;
import ai.tradepilot.notification.feed.Cursor;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeRepository;
import ai.tradepilot.signal.ailed.ReadyTradeStatus;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.secondlook.SecondLook;
import ai.tradepilot.signal.secondlook.SecondLookOutcome;
import ai.tradepilot.signal.secondlook.SecondLookRepository;
import ai.tradepilot.signal.secondlook.SecondLookScorer;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V24 {@code ready_trade} and its repository against a real database, and
 * the AI's ready trades and own plan surviving the decision's JSONB round trip (ADR-0037,
 * ADR-0039).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcReadyTradeRepositoryIT {

  private static final Instant OPEN = Instant.parse("2026-12-11T14:10:00Z");

  @Autowired private DecisionRepository decisions;
  @Autowired private ReadyTradeRepository repository;

  @Test
  void armsClosesOnceAndLinksTheFiredDecision() {
    ReadyTrade idea =
        new ReadyTrade(
            Direction.LONG,
            SetupType.BREAKOUT,
            4,
            4012,
            4004,
            4020,
            4028,
            0,
            45,
            "Buy a break above the range top.");
    Decision read = decisions.save(read(idea, OPEN));
    Decision loaded = decisions.findById(read.id()).orElseThrow();
    assertThat(loaded.judgement().readyTrades()).containsExactly(idea);
    assertThat(loaded.judgement().plan()).isNull();

    ArmedTrade armed =
        repository.save(
            new ArmedTrade(
                null, "XAUTUSD", read.id(), idea, 4, 6.5, 4005, OPEN, OPEN.plusSeconds(2700)));
    assertThat(repository.findWaiting()).extracting(ArmedTrade::id).contains(armed.id());

    assertThat(repository.close(armed.id(), ReadyTradeStatus.FIRED, "trigger", OPEN)).isTrue();
    assertThat(repository.close(armed.id(), ReadyTradeStatus.EXPIRED, "late", OPEN))
        .as("closes once")
        .isFalse();
    assertThat(repository.findWaiting()).extracting(ArmedTrade::id).doesNotContain(armed.id());
    repository.linkDecision(armed.id(), read.id());
  }

  @Autowired private org.springframework.jdbc.core.simple.JdbcClient jdbc;

  /**
   * R07: a ready trade claimed as fired whose check never ran (stop or crash in between) gets one
   * plain note, once; one with a decision, or fired just now, is left alone.
   */
  @Test
  void keepsTheTradeTypeOfAMapTrade() {
    ReadyTrade swing =
        new ReadyTrade(
            Direction.LONG,
            SetupType.BREAK_RETEST,
            4,
            4050,
            4022,
            4090,
            4120,
            4150,
            360,
            "Buy the retest of the broken hourly high.",
            TradingStyle.SWING);
    Decision read = decisions.save(read(swing, OPEN.plusSeconds(2 * 86_400)));
    assertThat(decisions.findById(read.id()).orElseThrow().judgement().readyTrades())
        .containsExactly(swing);

    ArmedTrade armed =
        repository.save(
            new ArmedTrade(
                null, "XAUTUSD", read.id(), swing, 4, 14, 4060, OPEN, OPEN.plusSeconds(21_600)));

    assertThat(repository.findWaiting())
        .filteredOn(t -> t.id().equals(armed.id()))
        .singleElement()
        .satisfies(t -> assertThat(t.idea().style()).isEqualTo(TradingStyle.SWING));
    repository.close(armed.id(), ReadyTradeStatus.EXPIRED, "test over", OPEN);
  }

  @Test
  void aFiredTradeWithNoDecisionIsMarkedNotActedOnOnce() {
    ReadyTrade idea =
        new ReadyTrade(
            Direction.SHORT, SetupType.BREAKOUT, 3, 4000, 4008, 3990, 3980, 0, 45, "Sell a break.");
    Decision read = decisions.save(read(idea, OPEN.plusSeconds(86_400)));
    ArmedTrade lost =
        repository.save(
            new ArmedTrade(
                null, "XAUTUSD", read.id(), idea, 3, 6.5, 4001, OPEN, OPEN.plusSeconds(2700)));
    ArmedTrade linked =
        repository.save(
            new ArmedTrade(
                null, "XAUTUSD", read.id(), idea, 3, 6.5, 4001, OPEN, OPEN.plusSeconds(2700)));
    ArmedTrade fresh =
        repository.save(
            new ArmedTrade(
                null, "XAUTUSD", read.id(), idea, 3, 6.5, 4001, OPEN, OPEN.plusSeconds(2700)));
    repository.close(lost.id(), ReadyTradeStatus.FIRED, "The price reached the trigger.", OPEN);
    repository.close(linked.id(), ReadyTradeStatus.FIRED, "The price reached the trigger.", OPEN);
    repository.linkDecision(linked.id(), read.id());
    repository.close(
        fresh.id(),
        ReadyTradeStatus.FIRED,
        "The price reached the trigger.",
        OPEN.plusSeconds(600));

    String note = "Not acted on: test.";
    assertThat(repository.markUnacted(OPEN.plusSeconds(300), note)).isEqualTo(1);
    assertThat(repository.markUnacted(OPEN.plusSeconds(300), note)).as("once").isZero();
    assertThat(detail(lost.id())).isEqualTo("The price reached the trigger. Not acted on: test.");
    assertThat(detail(linked.id())).isEqualTo("The price reached the trigger.");
    assertThat(detail(fresh.id())).isEqualTo("The price reached the trigger.");
    assertThat(repository.markUnacted(fresh.id(), "Not acted on: failed.")).isTrue();
    assertThat(repository.markUnacted(linked.id(), "Not acted on: failed.")).isFalse();
  }

  @Autowired private SecondLookRepository looks;
  @Autowired private AiSpendHistory spend;
  @Autowired private AlertFeed alerts;

  /**
   * ADR-0134: a second look is stored once, settled once and counted in the AI budget, and the
   * alert about a fired trade waits for the check and says why it was not taken.
   */
  @Test
  void aSecondLookIsStoredFollowedAndTold() {
    Instant at = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    ReadyTrade idea =
        new ReadyTrade(
            Direction.LONG, SetupType.BREAKOUT, 3, 4000, 3994, 4010, 0, 0, 45, "Buy a break.");
    Decision read = decisions.save(read(idea, OPEN.plusSeconds(4 * 86_400)));
    ArmedTrade armed =
        repository.save(
            new ArmedTrade(
                null, "XAUTUSD", read.id(), idea, 3, 6.5, 3999, at, at.plusSeconds(2700)));
    repository.close(armed.id(), ReadyTradeStatus.FIRED, "The price reached the trigger.", at);
    var before = new Cursor(0, at.minusMillis(1));
    var usedBefore = spend.usedSince(at.minusSeconds(1));

    assertThat(alerts.readyFired(before, 10)).as("still being checked").isEmpty();

    var look =
        new SecondLook(
            null,
            armed.id(),
            "XAUTUSD",
            Direction.LONG,
            at,
            new BigDecimal("4000"),
            new BigDecimal("3994"),
            new BigDecimal("4010"),
            SecondLookVerdict.SKIP,
            "The break fell back.",
            3200,
            null,
            "v1",
            "claude-opus-5-5",
            3000,
            200,
            new BigDecimal("0.016"),
            null,
            null,
            null);
    looks.save(look);
    looks.save(look);
    repository.linkDecision(armed.id(), read.id());

    assertThat(alerts.readyFired(before, 10))
        .singleElement()
        .satisfies(r -> assertThat(r.notTaken()).isEqualTo(read.skipDetail()));
    assertThat(spend.usedSince(at.minusSeconds(1)).calls()).isEqualTo(usedBefore.calls() + 1);
    assertThat(spend.usedSinceByModel(at.minusSeconds(1), "claude-opus").inputTokens())
        .isGreaterThanOrEqualTo(3000);

    var open = looks.findOpen().stream().filter(l -> l.readyTradeId() == armed.id()).toList();
    assertThat(open).hasSize(1);
    looks.settle(
        open.getFirst().id(),
        new SecondLookScorer.Result(SecondLookOutcome.STOP, new BigDecimal("-6"), at));
    assertThat(looks.findSince(at))
        .filteredOn(l -> l.readyTradeId() == armed.id())
        .singleElement()
        .satisfies(l -> {
          assertThat(l.points()).isEqualByComparingTo("-6");
          assertThat(l.settledAt()).isEqualTo(at);
          assertThat(l.priceAfter()).isNull();
        });
  }

  /** The stored closing note of one ready trade. */
  private String detail(long id) {
    return jdbc.sql("SELECT closed_detail FROM ready_trade WHERE id = :id")
        .param("id", id)
        .query(String.class)
        .single();
  }

  @Test
  void theAisOwnPlanSurvivesTheRoundTrip() {
    Decision saved =
        decisions.save(
            new Decision(
                null,
                "XAUTUSD",
                Timeframe.M5,
                OPEN.plusSeconds(300),
                OPEN.plusSeconds(605),
                new BigDecimal("4005"),
                MarketRegime.RANGING,
                "test",
                null,
                null,
                DecisionOutcome.SKIPPED,
                SkipReason.LOW_CONVICTION,
                "Conviction 2",
                new SetupJudgement(
                    true,
                    Direction.SHORT,
                    SetupType.LIQUIDITY_SWEEP,
                    2,
                    "x",
                    "y",
                    List.of(),
                    null,
                    new AiTradePlan(4011, 3998, 3990, 3982)),
                null,
                null,
                null));

    assertThat(decisions.findById(saved.id()).orElseThrow().judgement().plan().target3())
        .isEqualTo(3982);
  }

  /** A stored own read that stayed out but left a ready trade. */
  private static Decision read(ReadyTrade idea, Instant open) {
    return new Decision(
        null,
        "XAUTUSD",
        Timeframe.M5,
        open,
        open.plusSeconds(305),
        new BigDecimal("4005"),
        MarketRegime.RANGING,
        "test",
        null,
        null,
        DecisionOutcome.SKIPPED,
        SkipReason.NO_SETUP,
        "Waiting for the break",
        new SetupJudgement(
            false,
            null,
            SetupType.NONE,
            1,
            "-",
            "Waiting for the break.",
            List.of(),
            null,
            null,
            List.of(idea)),
        null,
        null,
        null);
  }
}
