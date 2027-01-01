package ai.tradepilot.workshop;

import static ai.tradepilot.workshop.MemoryWorkshop.card;
import static ai.tradepilot.workshop.MemoryWorkshop.finding;
import static ai.tradepilot.workshop.MemoryWorkshop.trade;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.workshop.League.Level;
import ai.tradepilot.workshop.League.Row;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

/** Joining, moving up and leaving in {@link League}. */
class LeagueTest {

  private static final Instant START = Instant.parse("2027-01-04T03:45:00Z");

  private final MemoryWorkshop workshop = new MemoryWorkshop();

  @Test
  void countsOnlyTradesAfterJoiningAndEachOnce() {
    StrategyCard card = card("A");
    workshop.regulars.add(card);
    workshop.plays.put(
        card.id(), List.of(trade(START.minusSeconds(7200), 9), trade(START.plusSeconds(60), 0.5)));
    league(START).playAll(workshop);
    league(START.plusSeconds(9000)).playAll(workshop);
    league(START.plusSeconds(9100)).playAll(workshop);

    Row row = league(START.plusSeconds(9200)).table(workshop).getFirst();
    assertThat(row.result().trades()).isEqualTo(1);
    assertThat(row.money()).isEqualTo(205_000);
    assertThat(row.level()).isEqualTo(Level.STARTING);
  }

  @Test
  void aFewWinsMoveNobodyUp() {
    play("Lucky", 29, i -> 1);
    assertThat(table().getFirst().level()).isEqualTo(Level.STARTING);
  }

  @Test
  void aLongSteadyProfitIsProvenAndAShakyOneIsNot() {
    play("Steady", 120, i -> i % 3 == 0 ? -0.5 : 1);
    Random random = new Random(3);
    play("Shaky", 120, i -> i == 0 ? 20 : random.nextGaussian());
    List<Row> table = table();
    assertThat(table).extracting(r -> r.member().card().kind()).containsExactly("Steady", "Shaky");
    assertThat(table).extracting(Row::level).containsExactly(Level.PROVEN, Level.AHEAD);
    assertThat(table.getFirst().curve()).isNotEmpty();
  }

  @Test
  void aLoserLeavesAfterEnoughTradesAndStaysInTheTable() {
    play("Loser", 40, i -> -0.2);
    // The account trades it, so it stays where the trader sees it.
    assertThat(table().getFirst().level()).isEqualTo(Level.BEHIND);
    workshop.regulars.clear();
    league(START.plus(Duration.ofDays(100))).playAll(workshop);
    assertThat(table().getFirst().level()).isEqualTo(Level.OUT);
    // It doesn't come back by itself.
    league(START.plus(Duration.ofDays(200))).playAll(workshop);
    assertThat(workshop.members).hasSize(1).noneMatch(LeagueMember::active);
  }

  @Test
  void findsJoinWhileThereIsRoomAndFailedOnesDont() {
    League league = league(START);
    List<Finding> findings = new ArrayList<>();
    findings.add(finding(card("Failed"), Verdict.FAILED));
    for (int i = 0; i < 5; i++) {
      findings.add(finding(card("Find " + i), Verdict.PROMISING));
    }
    league.welcome(workshop, new SearchReport(9, START, START, findings));
    assertThat(workshop.members)
        .extracting(m -> m.card().kind())
        .containsExactly("Find 0", "Find 1", "Find 2");

    for (int i = 0; i < 3; i++) {
      assertThat(league.add("test", card("Mine " + i))).isTrue();
    }
    assertThat(league.add("test", card("One too many"))).isFalse();
    assertThat(league.remove("test", 1)).isTrue();
    assertThat(league.remove("test", 1)).isFalse();
    assertThat(league.add("test", card("One too many"))).isTrue();
  }

  /** Lets a strategy trade twice a day from the start and plays it. */
  private void play(String kind, int trades, IntToDoubleFunction result) {
    StrategyCard card = card(kind);
    workshop.regulars.add(card);
    league(START).playAll(workshop);
    List<PlayedTrade> all = new ArrayList<>();
    for (int i = 0; i < trades; i++) {
      all.add(
          trade(START.plus(Duration.ofHours(12L * i)).plusSeconds(60), result.applyAsDouble(i)));
    }
    workshop.plays.put(card.id(), all);
    league(START.plus(Duration.ofDays(100))).playAll(workshop);
  }

  private List<Row> table() {
    return league(START.plus(Duration.ofDays(100))).table(workshop);
  }

  private League league(Instant now) {
    return new League(
        new StrategyAccounts(List.of(workshop)),
        workshop,
        new WorkshopSettings(true),
        Clock.fixed(now, ZoneOffset.UTC));
  }
}
