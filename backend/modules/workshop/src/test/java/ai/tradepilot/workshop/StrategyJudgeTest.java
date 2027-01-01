package ai.tradepilot.workshop;

import static ai.tradepilot.workshop.MemoryWorkshop.card;
import static ai.tradepilot.workshop.MemoryWorkshop.trade;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.workshop.Finding.Check;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

/** The honesty rules of {@link StrategyJudge} on made-up trades, two a day for 300 days. */
class StrategyJudgeTest {

  private static final Instant FROM = Instant.parse("2026-01-01T04:00:00Z");
  private static final int DAYS = 300;
  private static final Instant TO = FROM.plus(Duration.ofDays(DAYS));

  @Test
  void passesAnEdgeThatLastsAndBeatsLuck() {
    Random random = new Random(1);
    StrategyJudge judge = judge();
    judge.add(played("Edge", i -> 0.4 + random.nextGaussian()));
    addNoise(judge, 50);

    Finding best = judge.findings().getFirst();
    assertThat(best.card().kind()).isEqualTo("Edge");
    assertThat(best.verdict()).isEqualTo(Verdict.HELD_UP);
    assertThat(best.luckPct()).isLessThanOrEqualTo(StrategyJudge.MAX_LUCK_PCT);
    assertThat(best.checks()).hasSize(5).allMatch(Check::passed);
    assertThat(judge.tried()).isEqualTo(51);
  }

  @Test
  void passesNothingAmongManyTriesWithoutAnEdge() {
    StrategyJudge judge = judge();
    addNoise(judge, 300);
    assertThat(judge.findings())
        .extracting(Finding::verdict)
        .hasSize(StrategyJudge.KEPT)
        .doesNotContain(Verdict.HELD_UP);
  }

  @Test
  void failsWhatWorkedOnlyOnTheOlderPrices() {
    StrategyJudge judge = judge();
    judge.add(played("Faded", i -> i < DAYS * 2 * 0.7 ? (i % 2 == 0 ? 1 : -0.5) : -0.3));
    Finding faded = judge.findings().getFirst();
    assertThat(faded.verdict()).isEqualTo(Verdict.FAILED);
    assertThat(faded.older().average()).isPositive();
    assertThat(faded.unseen().average()).isNegative();
  }

  @Test
  void leavesOutWhatTradedTooLittleOrLost() {
    StrategyJudge judge = judge();
    judge.add(played("Loser", i -> -0.1));
    List<PlayedTrade> few = List.of(trade(FROM.plusSeconds(60), 5));
    judge.add(new StrategyAccount.Try(card("Rare"), few, FROM, TO));
    assertThat(judge.findings()).isEmpty();
    assertThat(judge.tried()).isEqualTo(2);
  }

  private static StrategyJudge judge() {
    return new StrategyJudge(FROM, TO);
  }

  /** Tries that only guess, each with a kind of its own. */
  private static void addNoise(StrategyJudge judge, int count) {
    Random random = new Random(7);
    for (int k = 0; k < count; k++) {
      judge.add(played("Noise " + k, i -> random.nextGaussian()));
    }
  }

  private static StrategyAccount.Try played(String kind, IntToDoubleFunction result) {
    List<PlayedTrade> trades = new ArrayList<>();
    for (int i = 0; i < DAYS * 2; i++) {
      trades.add(trade(FROM.plus(Duration.ofHours(12L * i)), result.applyAsDouble(i)));
    }
    return new StrategyAccount.Try(card(kind), trades, FROM, TO);
  }
}
