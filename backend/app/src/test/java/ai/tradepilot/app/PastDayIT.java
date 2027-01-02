package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.backtest.pastday.DayAnswer;
import ai.tradepilot.backtest.pastday.DayMarket;
import ai.tradepilot.backtest.pastday.PastDayGame;
import ai.tradepilot.backtest.pastday.PastDayGame.Score;
import ai.tradepilot.backtest.pastday.PastDayGameRepository;
import ai.tradepilot.backtest.pastday.PastDayRepository;
import ai.tradepilot.backtest.pastday.PastDayRun;
import ai.tradepilot.backtest.pastday.PastDayRun.Status;
import ai.tradepilot.backtest.pastday.PastDayService;
import ai.tradepilot.backtest.pastday.PlayerOrder;
import ai.tradepilot.backtest.pastday.PracticeRepository;
import ai.tradepilot.backtest.pastday.PracticeRound;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V88, stored runs, and their place in the daily AI cap (ADR-0200). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class PastDayIT {

  /** Far ahead, so the app's own runs and other tests' spending are not counted. */
  private static final Instant AT = Instant.parse("2040-01-02T05:00:00Z");

  private static final LocalDate DAY = LocalDate.of(2040, 1, 1);

  @Autowired private PastDayRepository runs;
  @Autowired private PastDayService days;
  @Autowired private PastDayGameRepository games;
  @Autowired private PracticeRepository practice;
  @Autowired private AiSpendHistory spending;
  @Autowired private JdbcClient jdbc;

  /** Leaves the table empty for other tests. */
  @AfterEach
  void cleanUp() {
    jdbc.sql("DELETE FROM past_day_ai").update();
    jdbc.sql("DELETE FROM practice_round").update();
    jdbc.sql("DELETE FROM past_day_game").update();
    jdbc.sql("DELETE FROM app_user WHERE email = 'past-day@example.com'").update();
  }

  @Test
  void bothAccountsOfferTheirMarkets() {
    assertThat(days.markets()).extracting(DayMarket::account).contains("DELTA", "ZERODHA");
  }

  @Test
  void aRunCountsAtItsMostUntilTheRealCostIsKnown() {
    UUID user = user();
    long id = runs.create(run(user), AT).orElseThrow();
    assertThat(runs.create(run(user), AT)).as("the same questions again").isEmpty();
    assertThat(spending.pastTestDollarsSince(AT)).isZero();

    assertThat(runs.reserve(id, new BigDecimal("2.50"), AT)).isTrue();
    runs.sent(id, "p1");
    assertThat(spending.pastTestDollarsSince(AT)).isEqualByComparingTo("2.50");
    assertThat(runs.open()).extracting(PastDayRun::providerId).containsExactly("p1");

    SetupJudgement quiet =
        new SetupJudgement(false, null, SetupType.NONE, 1, "", "Quiet.", List.of(), null);
    List<DayAnswer> answers = List.of(new DayAnswer(AT, quiet, null));
    runs.end(id, Status.DONE, new BigDecimal("0.40"), answers, null, AT);
    PastDayRun done = runs.newest(user, "BTCUSD", DAY).orElseThrow();
    assertThat(done.status()).isEqualTo(Status.DONE);
    assertThat(done.answers()).isEqualTo(answers);
    assertThat(spending.pastTestDollarsSince(AT)).isEqualByComparingTo("0.40");
    assertThat(runs.open()).isEmpty();
    assertThat(runs.create(run(user), AT)).as("already paid for").isEmpty();
  }

  @Test
  void aStoppedRunStaysStoppedAndMayBeStartedAgain() {
    UUID user = user();
    long id = runs.create(run(user), AT).orElseThrow();
    assertThat(runs.stop(id)).isTrue();
    assertThat(runs.reserve(id, BigDecimal.ONE, AT)).isFalse();
    assertThat(runs.stop(id)).isFalse();

    long second = runs.create(run(user), AT).orElseThrow();
    runs.note(second, "Waiting");
    assertThat(runs.waiting()).extracting(PastDayRun::note).containsExactly("Waiting");
    runs.end(second, Status.FAILED, null, List.of(), "No prices.", AT);
    assertThat(runs.newest(user, "BTCUSD", DAY).orElseThrow().costUsd()).isZero();
  }

  @Test
  void onlyTheFirstResultOfAHiddenDayCountsAndTheAiMayComeLater() {
    UUID user = user();
    PlayerOrder order =
        new PlayerOrder(AT, TradingStyle.INTRADAY, PlayerOrder.Side.BUY, 100, 120, null);
    Score won = new Score(new BigDecimal("42.5"), 1, 1);
    PastDayGame game =
        new PastDayGame(user, "BTCUSD", DAY, "USD", List.of(order), won, won, null, AT);

    assertThat(games.add(game)).isTrue();
    assertThat(games.add(game)).isFalse();
    assertThat(games.played(user, "BTCUSD")).containsExactly(DAY);
    assertThat(games.played(user, "XAUTUSD")).isEmpty();
    assertThat(games.games(user)).containsExactly(game);

    games.settle(game, new Score(new BigDecimal("-7"), 2, 0));
    assertThat(games.games(user).getFirst().ai().money()).isEqualByComparingTo("-7");
  }

  @Test
  void aPracticeRoundKeepsItsDayAndTakesItsResultFromTheGame() {
    UUID user = user();
    LocalDate today = DAY.plusDays(1);
    PracticeRound round = new PracticeRound(user, "DELTA", today, "BTCUSD", DAY, null);
    practice.add(round, AT);
    practice.add(new PracticeRound(user, "DELTA", today, "XAUTUSD", DAY, null), AT);
    assertThat(practice.rounds(user, "DELTA")).containsExactly(round);
    assertThat(practice.rounds(user, "ZERODHA")).isEmpty();
    assertThat(games.played(user, "BTCUSD")).as("not offered as another game").contains(DAY);

    Score won = new Score(new BigDecimal("42.5"), 1, 1);
    Score lost = new Score(new BigDecimal("-10"), 2, 0);
    games.add(new PastDayGame(user, "BTCUSD", DAY, "USD", List.of(), won, lost, null, AT));
    PracticeRound done = practice.rounds(user, "DELTA").getFirst();
    assertThat(done.result()).isEqualTo(new PracticeRound.Result("USD", won, lost));
    assertThat(done.result().stars()).isEqualTo(3);
  }

  private UUID user() {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO app_user (id, email, password_hash, role, status, created_at)
            VALUES (:id, 'past-day@example.com', 'x', 'USER', 'ACTIVE', now())
            """)
        .param("id", id)
        .update();
    return id;
  }

  private static PastDayRun run(UUID user) {
    return new PastDayRun(
        0,
        user,
        "BTCUSD",
        DAY,
        60,
        24,
        Status.WAITING,
        "m",
        "v",
        null,
        new BigDecimal("0.43"),
        null,
        null,
        null,
        List.of());
  }
}
