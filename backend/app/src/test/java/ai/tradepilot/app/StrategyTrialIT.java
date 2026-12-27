package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.research.adopt.StrategyTrial;
import ai.tradepilot.backtest.research.adopt.StrategyTrial.Outcome;
import ai.tradepilot.backtest.research.adopt.StrategyTrial.Practice;
import ai.tradepilot.backtest.research.adopt.StrategyTrialRepository;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.notification.feed.AlertFeed;
import ai.tradepilot.notification.feed.Cursor;
import ai.tradepilot.notification.feed.FeedSource;
import ai.tradepilot.notification.feed.TrialRow;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V79 and the stored trials of new strategies (ADR-0148). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class StrategyTrialIT {

  private static final String SYMBOL = "TRIALUSD";
  private static final Instant START = Instant.parse("2026-12-27T07:00:00Z");
  private static final Instant END = START.plus(3, ChronoUnit.DAYS);

  @Autowired private StrategyTrialRepository trials;
  @Autowired private AlertFeed feed;
  @Autowired private JdbcClient jdbc;

  private UUID user;

  /** One account. */
  @BeforeEach
  void setUp() {
    user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@trial.example.com")
        .update();
  }

  /** Leaves the database as other tests expect it. */
  @AfterEach
  void cleanUp() {
    jdbc.sql("DELETE FROM alert_cursor WHERE source LIKE 'TRIALS_EXTENDED:%'").update();
    jdbc.sql("DELETE FROM adopted_strategy WHERE symbol = 'TRIALUSD'").update();
    jdbc.sql("DELETE FROM app_user WHERE id = :u").param("u", user).update();
  }

  @Test
  void aTrialIsKeptUntilItEnds() {
    long id = adopt("a", null);
    assertThat(trials.onTrial(id)).as("adopted before trials existed").isFalse();

    trials.start(id, START, END);
    trials.record(id, new Practice(1, 2, 1, 0.75), START.plusSeconds(3600));

    assertThat(trials.onTrial(id)).isTrue();
    assertThat(trials.running(user))
        .containsExactly(new StrategyTrial(id, START, END, new Practice(1, 2, 1, 0.75)));
    assertThat(trials.finish(List.of(id), Outcome.PASSED, END)).isEqualTo(1);
    assertThat(trials.finish(List.of(id), Outcome.STARTED_BY_TRADER, END)).isZero();
    assertThat(trials.onTrial(id)).isFalse();
    assertThat(trials.running(user)).isEmpty();
  }

  @Test
  void aStoppedStrategyIsNoLongerFollowed() {
    long id = adopt("a", END);
    trials.start(id, START, END);
    assertThat(trials.running(user)).isEmpty();
  }

  @Test
  void onlyAStrategyThatMayHaveTradedHereIsNotNew() {
    long first = adopt("a", START);
    long again = adopt("a", null);
    assertThat(trials.tradedBefore(user, strategy(again, "a"))).as("before trials").isTrue();
    assertThat(trials.tradedBefore(user, strategy(again, "b"))).isFalse();

    trials.start(first, START, END);
    assertThat(trials.tradedBefore(user, strategy(again, "a"))).as("only practised").isFalse();
    trials.finish(List.of(first), Outcome.STARTED_BY_TRADER, START.plusSeconds(60));
    assertThat(trials.tradedBefore(user, strategy(again, "a"))).isTrue();
  }

  @Test
  void trialsThatEndedAreReadOncePerStrategyOrPlaybook() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    long byTrader = adopt("a", now);
    trials.start(byTrader, now.minus(3, ChronoUnit.DAYS), now);
    trials.finish(List.of(byTrader), Outcome.STARTED_BY_TRADER, now);
    long trending = adopt("b", null, "TRENDING");
    long sideways = adopt("c", null, "RANGING");
    for (long id : List.of(trending, sideways)) {
      trials.start(id, now.minus(3, ChronoUnit.DAYS), now);
      trials.record(id, new Practice(1, 2, 1, 0.75), now);
    }
    trials.finish(List.of(trending, sideways), Outcome.PASSED, now);

    List<TrialRow> rows = feed.trialsPassed(new Cursor(0, now.minusSeconds(1)), 20);

    assertThat(rows)
        .containsExactly(
            new TrialRow(sideways, user, SYMBOL, "SWING", "book", null, 2, 4, 2, 1.5, now));
    Cursor head = feed.head(FeedSource.TRIALS_PASSED);
    assertThat(head).isEqualTo(new Cursor(sideways, now));
    assertThat(feed.trialsPassed(head, 20)).isEmpty();
  }

  @Test
  void aLongerTrialIsFoundOnlyAfterItsLastCheckAndUntilItIsMarked() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    Instant end = now.minus(1, ChronoUnit.HOURS);
    long trending = adopt("b", null, "TRENDING");
    long sideways = adopt("c", null, "RANGING");
    trials.start(trending, end.minus(3, ChronoUnit.DAYS), end);
    trials.start(sideways, end.minus(3, ChronoUnit.DAYS), end);
    Practice lost = new Practice(0, 2, 0, -1.2);
    assertThat(extended()).as("never checked").isEmpty();
    trials.record(trending, lost, end.plusSeconds(60));
    trials.record(sideways, lost, end.minusSeconds(60));
    assertThat(extended()).as("one part last checked before the end").isEmpty();
    trials.record(sideways, lost, now);
    assertThat(extended()).as("the check may still end it").isEmpty();

    trials.record(sideways, lost, end.plusSeconds(60));
    assertThat(extended())
        .containsExactly(
            new TrialRow(sideways, user, SYMBOL, "SWING", "book", null, 0, 4, 0, -2.4, null));

    feed.markTrialExtended(sideways);
    assertThat(extended()).isEmpty();
  }

  /** This account's trials that go on and were not told yet. */
  private List<TrialRow> extended() {
    return feed.trialsExtended(100).stream().filter(r -> r.userId().equals(user)).toList();
  }

  /** Stores one part of a playbook in use. */
  private long adopt(String candidate, Instant retiredAt, String regime) {
    long id = adopt(candidate, Instant.EPOCH);
    jdbc.sql(
            "UPDATE adopted_strategy SET playbook_id = 'book', regime = :regime,"
                + " retired_at = CAST(:retired AS TIMESTAMPTZ) WHERE id = :id")
        .param("regime", regime)
        .param("retired", retiredAt == null ? null : retiredAt.toString())
        .param("id", id)
        .update();
    return id;
  }

  /** Stores an adoption, in use or stopped. */
  private long adopt(String candidate, Instant retiredAt) {
    return jdbc.sql(
            "INSERT INTO adopted_strategy (user_id, symbol, style, candidate_id, strategy,"
                + " adopted_at, retired_at) VALUES (:user, :symbol, 'SWING', :candidate,"
                + " '{}'::jsonb, now(), CAST(:retired AS TIMESTAMPTZ)) RETURNING id")
        .param("user", user)
        .param("symbol", SYMBOL)
        .param("candidate", candidate)
        .param("retired", retiredAt == null ? null : retiredAt.toString())
        .query(Long.class)
        .single();
  }

  private static AdoptedStrategy strategy(long id, String candidate) {
    return new AdoptedStrategy(
        id,
        SYMBOL,
        TradingStyle.SWING,
        SetupFamily.BREAKOUT,
        Timeframe.H1,
        Map.of(),
        BigDecimal.ONE,
        BigDecimal.TEN,
        BigDecimal.ZERO,
        24,
        candidate,
        START);
  }
}
