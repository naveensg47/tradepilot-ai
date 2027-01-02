package ai.tradepilot.backtest.pastday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.backtest.pastday.PastDayGame.Score;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** One round a day, stars and the row of days (ADR-0205). */
class PracticeRoundsTest {

  private static final UUID USER = UUID.randomUUID();

  /** A Tuesday in India, while it is still Monday in UTC. */
  private static final Instant NOW = Instant.parse("2027-01-04T19:00:00Z");

  private static final LocalDate TUESDAY = LocalDate.of(2027, 1, 5);
  private static final LocalDate PAST = LocalDate.of(2026, 12, 30);

  private final PastDayService days = mock(PastDayService.class);
  private final PastDayGames games = mock(PastDayGames.class);
  private final Stored stored = new Stored();
  private final PracticeRounds practice =
      new PracticeRounds(days, games, stored, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void theDaysRoundStaysTheSameAndTheOtherMarketStepsIn() {
    when(days.markets())
        .thenReturn(
            List.of(
                new DayMarket("NIFTY50", "Nifty 50", "ZERODHA", List.of(PAST)),
                new DayMarket("SENSEX", "Sensex", "ZERODHA", List.of(PAST)),
                new DayMarket("BTCUSD", "Bitcoin", "DELTA", List.of(PAST))));
    when(games.hidden(USER, "NIFTY50")).thenThrow(new IllegalStateException("none left"));
    when(games.hidden(USER, "SENSEX")).thenReturn(PAST, PAST.minusDays(1));

    PracticeRound first = practice.start(USER, "ZERODHA");

    assertThat(first).isEqualTo(round(TUESDAY, "SENSEX", null));
    assertThat(practice.start(USER, "ZERODHA")).isEqualTo(first);
    assertThatThrownBy(() -> practice.start(USER, "OTHER"))
        .isInstanceOf(IllegalArgumentException.class);

    when(games.hidden(USER, "BTCUSD")).thenThrow(new IllegalStateException("none left"));
    assertThatThrownBy(() -> practice.start(USER, "DELTA")).hasMessage("none left");
  }

  @Test
  void aRowSurvivesTheWeekendAndTodayMayStillCome() {
    for (int day : new int[] {29, 30, 31}) {
      finished(LocalDate.of(2026, 12, day));
    }
    finished(LocalDate.of(2027, 1, 1));
    finished(LocalDate.of(2027, 1, 4));
    stored.rounds.add(round(TUESDAY, "NIFTY50", null));
    assertThat(practice.standing(USER, "ZERODHA"))
        .returns(5, PracticeRounds.Standing::streak)
        .returns(5, PracticeRounds.Standing::best)
        .returns(TUESDAY, PracticeRounds.Standing::on);

    stored.rounds.removeIf(r -> r.on().equals(LocalDate.of(2027, 1, 4)));
    assertThat(practice.standing(USER, "ZERODHA"))
        .returns(0, PracticeRounds.Standing::streak)
        .returns(4, PracticeRounds.Standing::best);
  }

  @Test
  void starsNeedATradeAndAResult() {
    assertThat(result(50, 1, -20).stars()).isEqualTo(3);
    assertThat(result(50, 1, 80).stars()).isEqualTo(2);
    assertThat(result(-10, 2, -20).stars()).isEqualTo(2);
    assertThat(result(-30, 2, -20).stars()).isEqualTo(1);
    assertThat(result(0, 0, -20).stars()).as("stayed out").isEqualTo(1);
  }

  private void finished(LocalDate on) {
    stored.rounds.add(round(on, "NIFTY50", result(10, 1, 20)));
  }

  private static PracticeRound round(LocalDate on, String market, PracticeRound.Result result) {
    return new PracticeRound(USER, "ZERODHA", on, market, PAST, result);
  }

  private static PracticeRound.Result result(int own, int trades, int rules) {
    return new PracticeRound.Result(
        "INR",
        new Score(BigDecimal.valueOf(own), trades, 0),
        new Score(BigDecimal.valueOf(rules), 1, 0));
  }

  /** Rounds in memory; like the table, the first one of a day counts. */
  private static final class Stored implements PracticeRepository {
    private final List<PracticeRound> rounds = new ArrayList<>();

    @Override
    public void add(PracticeRound round, Instant at) {
      if (rounds.stream().noneMatch(r -> r.on().equals(round.on()))) {
        rounds.add(round);
      }
    }

    @Override
    public List<PracticeRound> rounds(UUID userId, String account) {
      return rounds.stream().filter(r -> r.account().equals(account)).toList();
    }
  }
}
